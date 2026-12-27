package cn.lanshare.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.PKCS8EncodedKeySpec;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.Cipher;
import javax.crypto.KeyAgreement;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import javax.net.ssl.*;

/** Local discovery and mutually authenticated TLS connections. */
final class PeerDiscovery implements AutoCloseable {
    private static final int PORT = 43128;
    private static final long PAIR_TIMEOUT = 60000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final Context app;
    private final SharedPreferences preferences;
    private final Host host;
    private final Identity identity;
    private final SSLContext tls;
    private final Map<String,Device> trusted = new LinkedHashMap<>(), blocked = new LinkedHashMap<>(), seen = new LinkedHashMap<>();
    private final Map<String,Grant> grants = new ConcurrentHashMap<>();
    private final Map<Socket,String> sockets = new ConcurrentHashMap<>();
    private final Map<String,Long> requests = new HashMap<>();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final ThreadPoolExecutor workers = new ThreadPoolExecutor(0,36,30,TimeUnit.SECONDS,new SynchronousQueue<>());
    private volatile NetworkInfo network;
    private volatile SSLServerSocket server;
    private volatile DatagramSocket udp;
    private WifiManager.MulticastLock multicast;
    private volatile Pair pair;
    private String requestedPeer = "";
    private volatile String mode = "trusted", error = "";
    private volatile long until;
    private volatile boolean nearbyEnabled;
    private volatile boolean foreground = true, stopped;

    interface Host {
        boolean available(String kind,boolean initiator);
        boolean hosting();
        Share openHost(NetworkInfo network) throws Exception;
        void openedClient(Link link) throws Exception;
    }
    interface Associate { void connected(int port, String id, String ip); }
    interface Valid { boolean active(); }
    static final class Share {
        final String url;
        final Valid valid;
        final Associate associate;
        Share(String url, Valid valid, Associate associate) { this.url=url;this.valid=valid;this.associate=associate; }
    }
    static final class NetworkInfo {
        final Network network;
        final InetAddress address;
        final int bits;
        final boolean wifi;
        NetworkInfo(Network network,InetAddress address,int bits,boolean wifi) {
            this.network=network;this.address=address;this.bits=bits;this.wifi=wifi;
        }
        boolean same(NetworkInfo other) { return other!=null&&network.equals(other.network)&&address.equals(other.address); }
        boolean local(InetAddress remote) {
            byte[] a=address.getAddress(),b=remote.getAddress();
            if(a.length!=4||b.length!=4)return false;
            int left=bits;
            for(int i=0;i<4&&left>0;i++,left-=8){int mask=0xff<<(8-Math.min(left,8));if(((a[i]^b[i])&mask)!=0)return false;}
            return true;
        }
        InetAddress broadcast() throws Exception {
            byte[] bytes=address.getAddress().clone();int left=bits;
            for(int i=0;i<4;i++,left-=8){int mask=left<=0?0:0xff<<(8-Math.min(left,8));bytes[i]=(byte)(bytes[i]|~mask);}
            return InetAddress.getByAddress(bytes);
        }
    }
    static final class Device {
        final String id,name,kind,ip,cert;
        final int port;
        final long lastSeen;
        Device(String id,String name,String kind,String ip,String cert,int port,long seen) {
            this.id=id;this.name=name;this.kind=kind;this.ip=ip;this.cert=cert;this.port=port;this.lastSeen=seen;
        }
        JSONObject json(boolean online) { return object("id",id,"name",name,"kind",kind,"ip",ip,"cert",cert,"port",port,"online",online); }
        static Device from(JSONObject item,long seen) throws Exception {
            String cert=item.getString("cert"),id=item.getString("id");
            if(!hex(id)||!id.equals(fingerprint(certificate(decode(cert)).getEncoded())))throw new IOException("Invalid device identity");
            String name=item.getString("name"),kind=item.getString("kind");
            if(name.length()>80||!("phone".equals(kind)||"computer".equals(kind)))throw new IOException("Invalid device");
            int port=item.getInt("port");if(port<0||port>65535)throw new IOException("Invalid port");
            return new Device(id,name,kind,item.optString("ip"),cert,port,seen);
        }
    }
    static final class Link {
        final String url,grant;
        final Device peer;
        final PeerDiscovery discovery;
        Link(PeerDiscovery discovery,Device peer,String grant,String url) {
            this.discovery=discovery;this.peer=peer;this.grant=grant;this.url=url;
        }
        Socket open() throws IOException {
            try {
                SSLSocket socket=discovery.connect(peer);
                writeFrame(socket,object("op","data","grant",grant));
                if(!"ready".equals(readFrame(socket).optString("op"))){socket.close();throw new IOException("Share unavailable");}
                socket.setSoTimeout(30000);
                return socket;
            } catch(IOException error){throw error;} catch(Exception error){throw new IOException(error);}
        }
    }
    private static final class Grant {
        final String peer;
        final Share share;
        Grant(String peer,Share share){this.peer=peer;this.share=share;}
    }
    private static final class Pair {
        final String id;
        volatile Device peer;
        final SSLSocket socket;
        final boolean initiator;
        boolean byIp;
        final long until=System.currentTimeMillis()+PAIR_TIMEOUT;
        volatile String code;
        volatile boolean confirmed,remember,automatic,cancelled;
        Pair(String id,Device peer,SSLSocket socket,boolean initiator){this.id=id;this.peer=peer;this.socket=socket;this.initiator=initiator;}
    }

    PeerDiscovery(Context context,Host host) throws Exception {
        app=context.getApplicationContext();this.host=host;
        preferences=app.getSharedPreferences("lan-discovery",Context.MODE_PRIVATE);
        if("hidden".equals(preferences.getString("visibility","trusted")))mode="hidden";
        identity=Identity.load(preferences);
        tls=identity.context();
        readList("trust",trusted);readList("blocked",blocked);
        scheduler.scheduleWithFixedDelay(()->{try{tick();}catch(Exception ignored){}},0,2400,TimeUnit.MILLISECONDS);
    }
    private void readList(String key,Map<String,Device> list)throws Exception{
        JSONArray values=new JSONArray(preferences.getString(key,"[]"));
        for(int i=0;i<values.length();i++){Device item=Device.from(values.getJSONObject(i),0);list.put(item.id,item);}
    }
    private synchronized void saveLists(){
        JSONArray a=new JSONArray(),b=new JSONArray();for(Device d:trusted.values())a.put(d.json(false));for(Device d:blocked.values())b.put(d.json(false));
        if(!preferences.edit().putString("trust",a.toString()).putString("blocked",b.toString()).putString("visibility","hidden".equals(mode)?"hidden":"trusted").commit())throw new IllegalStateException("无法保存设备信任");
    }
    synchronized JSONObject snapshot(){
        JSONArray a=new JSONArray(),b=new JSONArray(),c=new JSONArray();
        for(Device d:trusted.values()){Device online=seen.get(d.id);a.put((online==null?d:online).json(online!=null));}
        for(Device d:seen.values())if(!trusted.containsKey(d.id)&&!blocked.containsKey(d.id))b.put(d.json(true));
        for(Device d:blocked.values())c.put(d.json(false));
        Pair p=pair;
        return object("mode",publicNow()?"public":nearbyEnabled&&"trusted".equals(mode)?"trusted":"off",
                "visibility",mode,"until",until,"ready",server!=null&&udp!=null,"error",error,"trusted",a,"others",b,"blocked",c,
                "ipReady",server!=null&&server.getLocalPort()==PORT,
                "connecting",p==null?requestedPeer:p.peer.id,
                "pairing",p==null||p.code==null||p.automatic||p.cancelled?JSONObject.NULL:object("id",p.id,"peer",p.peer.name,"ip",p.peer.ip,"kind",p.peer.kind,"code",p.code,"until",p.until,"confirmed",p.confirmed,"trust",p.remember));
    }
    synchronized void makeDiscoverable(boolean value){
        if(!value){endHosting(true);return;}
        if(!host.hosting())return;
        nearbyEnabled=true;
        until=System.currentTimeMillis()+300000;
        refresh();
    }
    synchronized void setTrustedDiscovery(boolean value){
        mode=value?"trusted":"hidden";
        saveLists();
        refresh();
    }
    synchronized void endHosting(){endHosting(false);}
    private synchronized void endHosting(boolean nearbyOnly){
        nearbyEnabled=false;
        until=0;
        if(pair!=null&&!pair.initiator&&!(nearbyOnly&&pair.byIp))cancelPair(pair);
        refresh();
    }
    private boolean publicNow(){return System.currentTimeMillis()<until;}
    void refresh(){
        scheduler.execute(()->{try{tick();}catch(Exception ignored){}});
    }
    void foreground(boolean value){foreground=value;}
    synchronized void manage(String id,String action){
        Device d=trusted.get(id);if(d==null)d=seen.get(id);if(d==null)d=blocked.get(id);if(d==null)return;
        if("unblock".equals(action))blocked.remove(id);
        else{trusted.remove(id);if("block".equals(action)){blocked.put(id,d);seen.remove(id);
            for(Map.Entry<String,Grant> entry:grants.entrySet())if(entry.getValue().peer.equals(id))grants.remove(entry.getKey());
            if(pair!=null&&id.equals(pair.peer.id))cancelPair(pair);
            for(Map.Entry<Socket,String> entry:sockets.entrySet())if(id.equals(entry.getValue()))closeInBackground(entry.getKey());}}
        saveLists();
    }

    private NetworkInfo networkInfo(){
        ConnectivityManager cm=(ConnectivityManager)app.getSystemService(Context.CONNECTIVITY_SERVICE);
        NetworkInfo wired=null;
        for(Network candidate:cm.getAllNetworks()){
            NetworkCapabilities caps=cm.getNetworkCapabilities(candidate);LinkProperties links=cm.getLinkProperties(candidate);
            if(caps==null||links==null||!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))continue;
            boolean wifi=caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
            if(!wifi&&!caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))continue;
            for(LinkAddress address:links.getLinkAddresses())if(address.getAddress() instanceof Inet4Address&&address.getAddress().isSiteLocalAddress()){
                NetworkInfo info=new NetworkInfo(candidate,address.getAddress(),address.getPrefixLength(),wifi);
                if(wifi)return info;wired=info;break;
            }
        }return wired;
    }
    private void startNetwork(NetworkInfo next)throws Exception{
        stopNetwork();
        network=next;if(next==null)return;
        SSLServerSocket srv=(SSLServerSocket)tls.getServerSocketFactory().createServerSocket();
        srv.setNeedClientAuth(true);enableProtocols(srv);
        try { srv.bind(new InetSocketAddress(next.address,PORT),24); }
        catch(java.net.BindException occupied) { srv.bind(new InetSocketAddress(next.address,0),24); }
        server=srv;
        DatagramSocket ds=new DatagramSocket(null);udp=ds;ds.setReuseAddress(true);next.network.bindSocket(ds);ds.bind(new InetSocketAddress(PORT));ds.setBroadcast(true);
        if(next.wifi){WifiManager wm=(WifiManager)app.getSystemService(Context.WIFI_SERVICE);multicast=wm.createMulticastLock("LanShareDiscovery");multicast.setReferenceCounted(false);multicast.acquire();}
        new Thread(()->accept(srv),"LanShare-Peer-Accept").start();
        new Thread(()->receive(ds,next),"LanShare-Peer-Discovery").start();
    }
    private void stopNetwork(){
        SSLServerSocket srv=server;server=null;if(srv!=null)try{srv.close();}catch(IOException ignored){}
        DatagramSocket ds=udp;udp=null;if(ds!=null)ds.close();
        for(Socket socket:sockets.keySet())closeSocket(socket);
        if(multicast!=null){if(multicast.isHeld())multicast.release();multicast=null;}
        synchronized(this){seen.clear();grants.clear();}
    }
    private void tick()throws Exception{
        if(stopped)return;
        for(Socket socket:sockets.keySet())if(socket.isClosed())sockets.remove(socket);
        for(Map.Entry<String,Grant> entry:grants.entrySet())if(!entry.getValue().share.valid.active())grants.remove(entry.getKey(),entry.getValue());
        NetworkInfo next=networkInfo();
        if(next==null){if(server!=null)stopNetwork();network=null;return;}
        if(server==null||!next.same(network)){
            try{startNetwork(next);error="";}catch(Exception e){stopNetwork();network=null;error="自动发现暂不可用，可使用连接码";return;}
        }
        final List<Device> peers;
        final String visibility;
        long now=System.currentTimeMillis();
        synchronized(this){
            if(until!=0&&now>=until)until=0;
            Iterator<Device> iterator=seen.values().iterator();while(iterator.hasNext())if(now-iterator.next().lastSeen>11000)iterator.remove();
            peers=new ArrayList<>(trusted.values());visibility=mode;
        }
        if(!nearbyEnabled||!foreground||!host.hosting()||udp==null)return;
        String name=PhoneShareServer.nickname(app);if(name.isEmpty())name=android.os.Build.MODEL;
        byte[] payload=bytes(object("id",identity.id,"name",name,"kind","phone","port",server.getLocalPort(),"time",now,"cert",identity.encoded));
        if(publicNow())send(object("v",2,"type","public","payload",encode(payload),"signature",encode(identity.sign(payload))));
        if("hidden".equals(visibility))return;
        for(Device d:peers)try{
            byte[] nonce=randomBytes(12);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE,new SecretKeySpec(identity.shared(d.cert),"AES"),new GCMParameterSpec(128,nonce));
            send(object("v",2,"type","private","from",identity.id,"to",d.id,"nonce",encode(nonce),"body",encode(cipher.doFinal(payload))));
        }catch(Exception ignored){}
    }
    private void send(JSONObject packet)throws Exception{
        DatagramSocket socket=udp;NetworkInfo info=network;if(socket==null||info==null)return;
        byte[] bytes=bytes(packet);socket.send(new DatagramPacket(bytes,bytes.length,info.broadcast(),PORT));
    }
    private void receive(DatagramSocket socket,NetworkInfo info){
        byte[] buffer=new byte[6001];
        while(!socket.isClosed())try{
            DatagramPacket datagram=new DatagramPacket(buffer,buffer.length);socket.receive(datagram);
            if(datagram.getLength()>6000||!info.local(datagram.getAddress()))continue;
            JSONObject packet=new JSONObject(new String(buffer,0,datagram.getLength(),StandardCharsets.UTF_8));
            if(packet.optInt("v")!=2)continue;
            byte[] payload;String type=packet.optString("type");
            if("private".equals(type)){
                if(!identity.id.equals(packet.optString("to")))continue;
                Device peer; synchronized(this){peer=trusted.get(packet.optString("from"));}
                if(peer==null)continue;
                Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(identity.shared(peer.cert),"AES"),new GCMParameterSpec(128,decode(packet.getString("nonce"))));
                payload=cipher.doFinal(decode(packet.getString("body")));
                if(!peer.id.equals(new JSONObject(new String(payload,StandardCharsets.UTF_8)).getString("id")))continue;
            }else if("public".equals(type)){
                payload=decode(packet.getString("payload"));JSONObject candidate=new JSONObject(new String(payload,StandardCharsets.UTF_8));
                synchronized(this){if(blocked.containsKey(candidate.optString("id")))continue;}
                Signature signature=Signature.getInstance("SHA256withECDSA");signature.initVerify(certificate(decode(candidate.getString("cert"))).getPublicKey());signature.update(payload);
                if(!signature.verify(decode(packet.getString("signature"))))continue;
            }else continue;
            JSONObject value=new JSONObject(new String(payload,StandardCharsets.UTF_8));value.put("ip",datagram.getAddress().getHostAddress());
            Device item=Device.from(value,System.currentTimeMillis());
            if(item.id.equals(identity.id)||item.port==0||Math.abs(System.currentTimeMillis()-value.getLong("time"))>30000)continue;
            synchronized(this){if(!blocked.containsKey(item.id)&&(seen.containsKey(item.id)||seen.size()<256))seen.put(item.id,item);}
        }catch(Exception ignored){}
    }

    private void accept(SSLServerSocket listener){
        while(!listener.isClosed())try{
            SSLSocket socket=(SSLSocket)listener.accept();
            if(sockets.size()>=36){socket.close();continue;}
            sockets.put(socket,"");
            try{workers.execute(()->incoming(socket));}catch(RejectedExecutionException e){sockets.remove(socket);closeSocket(socket);}
        }catch(IOException e){break;}
    }

    private Device authenticate(SSLSocket socket,String name,String kind,int port)throws Exception{
        X509Certificate cert=(X509Certificate)socket.getSession().getPeerCertificates()[0];
        String id=fingerprint(certificate(cert.getEncoded()).getEncoded());
        NetworkInfo info=network;
        if(info==null||!info.local(socket.getInetAddress()))throw new IOException("设备不在当前局域网");
        synchronized(this){if(blocked.containsKey(id))throw new IOException("设备已屏蔽");}
        sockets.put(socket,id);
        return new Device(id,name,kind,socket.getInetAddress().getHostAddress(),encode(cert.getEncoded()),port,System.currentTimeMillis());
    }
    private SSLSocket dial(String ip,int port)throws Exception{
        NetworkInfo info=network;if(info==null)throw new IOException("网络未连接");
        Socket raw=info.network.getSocketFactory().createSocket();
        try{
            raw.connect(new InetSocketAddress(ip,port),4000);
            SSLSocket socket=(SSLSocket)tls.getSocketFactory().createSocket(raw,ip,port,true);
            enableProtocols(socket);socket.setSoTimeout(6000);socket.startHandshake();socket.setSoTimeout(70000);
            return socket;
        }catch(Exception e){closeSocket(raw);throw e;}
    }
    private SSLSocket connect(Device peer)throws Exception{
        SSLSocket socket=dial(peer.ip,peer.port);
        try{
            Device actual=authenticate(socket,peer.name,peer.kind,peer.port);
            if(!actual.id.equals(peer.id))throw new IOException("设备身份已变化");
            return socket;
        }catch(Exception e){sockets.remove(socket);closeSocket(socket);throw e;}
    }
    synchronized boolean requestIp(String ip){
        if(pair!=null||!requestedPeer.isEmpty()||!host.available("computer",true)){error="请先结束当前连接";return false;}
        try {
            if(network==null||server==null||!network.local(InetAddress.getByName(ip))){
                error="请输入当前局域网内的 IP 地址";return false;
            }
        } catch(IOException invalid){error="IP 地址无效";return false;}
        error="";
        requestedPeer=ip;
        try { workers.execute(()->outgoing(null,ip));return true; }
        catch(RejectedExecutionException busy){requestedPeer="";error="连接繁忙，请稍后重试";return false;}
    }
    synchronized void request(String id){
        if(pair!=null||!requestedPeer.isEmpty())return;
        Device peer=seen.get(id);if(peer==null||blocked.containsKey(id)){error="设备已离线";return;}
        if(!host.available(peer.kind,true)){error="请先结束当前连接";return;}
        error="";
        requestedPeer=id;
        try{workers.execute(()->outgoing(peer,null));}
        catch(RejectedExecutionException e){requestedPeer="";error="连接繁忙，请稍后重试";}
    }
    private void outgoing(Device peer,String ip){
        Pair connecting=null;SSLSocket socket=null;
        try{
            if(ip==null)socket=connect(peer);
            else{
                socket=dial(ip,PORT);
                peer=authenticate(socket,ip,"computer",PORT);
                socket.setSoTimeout(6000);
            }
            synchronized(this){
                if(pair!=null)throw new IOException("正在连接其他设备");
                connecting=new Pair(random(),peer,socket,true);
                connecting.byIp=ip!=null;
                pair=connecting;
            }
            pairing(connecting,null);
        }catch(Exception e){if(connecting==null||!connecting.cancelled)error=ip==null?"连接未完成，请重新连接":"IP 连接未完成，请确认对方已开启分享、两端已更新且处于同一局域网";}
        finally{if(socket!=null){sockets.remove(socket);closeSocket(socket);}synchronized(this){requestedPeer="";if(pair==connecting)pair=null;}}
    }
    private void incoming(SSLSocket socket){
        Pair connecting=null;
        try{
            socket.setSoTimeout(5000);socket.startHandshake();socket.setSoTimeout(70000);
            Device peer=authenticate(socket,"设备","phone",0);
            JSONObject first=readFrame(socket);String operation=first.optString("op");
            if("data".equals(operation)){tunnel(socket,peer.id,first.optString("grant"));return;}
            if(!"pair".equals(operation)||first.optInt("flow")!=2)return;
            String id=first.getString("id"),name=first.getString("name"),kind=first.getString("kind");
            int port=first.getInt("port");
            if(!hex(id)||!hex(first.getString("commit"))||name.length()>80||port<1||port>65535||!Arrays.asList("phone","computer").contains(kind))return;
            synchronized(this){
                boolean byIp=first.optBoolean("byIp")&&socket.getLocalPort()==PORT;
                if(!foreground||!host.available(kind,false)||pair!=null||
                        (!byIp&&(!nearbyEnabled||(!publicNow()&&("hidden".equals(mode)||!trusted.containsKey(peer.id))))))return;
                long now=System.currentTimeMillis();Long last=requests.get(peer.ip);
                if(last!=null&&now-last<2500)return;
                if(requests.size()>256)requests.clear();requests.put(peer.ip,now);
                connecting=new Pair(id,new Device(peer.id,name,kind,peer.ip,peer.cert,port,now),socket,false);
                connecting.byIp=byIp;pair=connecting;
            }
            pairing(connecting,first);
        }catch(Exception e){android.util.Log.d("LanShare","发现请求结束: "+e.getClass().getSimpleName()+": "+e.getMessage());}
        finally{sockets.remove(socket);closeSocket(socket);synchronized(this){if(pair==connecting)pair=null;}}
    }
    private void pairing(Pair current,JSONObject first)throws Exception{
        SSLSocket socket=current.socket;Device peer=current.peer;String id=current.id,nonce=random();
        boolean trustedPeer; synchronized(this){trustedPeer=trusted.containsKey(peer.id);}
        if(current.initiator){
            String name=PhoneShareServer.nickname(app);if(name.isEmpty())name=android.os.Build.MODEL;
            writeFrame(socket,object("op","pair","flow",2,"id",id,"commit",commit(id,nonce),"trusted",trustedPeer,
                    "name",name,"kind","phone","port",server.getLocalPort(),"byIp",current.byIp));
            first=readFrame(socket);
            if(!"challenge".equals(first.optString("op"))||first.optInt("flow")!=2||!id.equals(first.optString("id"))||!hex(first.getString("commit")))throw new IOException("连接验证无效");
            if(current.byIp){
                String kind=first.getString("kind"),remoteName=first.getString("name");
                if(remoteName.length()>80||!Arrays.asList("phone","computer").contains(kind))throw new IOException("分享设备信息无效");
                current.peer=peer=new Device(peer.id,remoteName,kind,peer.ip,peer.cert,peer.port,peer.lastSeen);
                socket.setSoTimeout(70000);
            }
            writeFrame(socket,object("op","reveal","nonce",nonce));
        }else {
            JSONObject response=object("op","challenge","flow",2,"id",id,"commit",commit(id,nonce),"trusted",trustedPeer,"port",server.getLocalPort());
            if(current.byIp){
                String name=PhoneShareServer.nickname(app);
                response.put("name",name.isEmpty()?android.os.Build.MODEL:name).put("kind","phone");
            }
            writeFrame(socket,response);
        }
        JSONObject reveal=readFrame(socket);String remoteNonce=reveal.getString("nonce");
        if(!"reveal".equals(reveal.optString("op"))||!hex(remoteNonce)||!commit(id,remoteNonce).equals(first.getString("commit")))throw new IOException("连接验证无效");
        if(!current.initiator)writeFrame(socket,object("op","reveal","nonce",nonce));
        current.code=codeFor(id,current.initiator?identity.id:peer.id,current.initiator?peer.id:identity.id,current.initiator?nonce:remoteNonce,current.initiator?remoteNonce:nonce);
        if(trustedPeer&&first.optBoolean("trusted")){current.automatic=true;confirm(id,true);}
        if(!"confirm".equals(readFrame(socket).optString("op")))throw new IOException("对方取消连接");
        while(!current.confirmed&&!current.cancelled&&System.currentTimeMillis()<current.until&&!socket.isClosed())Thread.sleep(100);
        if(current.cancelled)throw new IOException("连接已取消");
        if(!current.confirmed||socket.isClosed())throw new IOException("连接验证已超时");
        if(!current.initiator){
            Share share=host.openHost(network);
            String grant=random();grants.put(grant,new Grant(peer.id,share));
            try {
                writeFrame(socket,object("op","share","grant",grant,"url",share.url));
                if(!"ack".equals(readFrame(socket).optString("op")))throw new IOException("连接未完成");
            } catch(Exception error) { grants.remove(grant);throw error; }
        }else{
            JSONObject share=readFrame(socket);String grant=share.getString("grant"),url=share.getString("url");
            URL endpoint=new URL(url);
            if(!"share".equals(share.optString("op"))||!hex(grant)||
                    !"http".equals(endpoint.getProtocol())||!"127.0.0.1".equals(endpoint.getHost())||
                    endpoint.getUserInfo()!=null||endpoint.getQuery()!=null||endpoint.getRef()!=null||!endpoint.getPath().matches("/s/[a-f0-9]{48}")||
                    endpoint.getPort()<1||endpoint.getPort()>65535)throw new IOException("分享地址无效");
            if(current.cancelled)throw new IOException("连接已取消");
            host.openedClient(new Link(this,peer,grant,url));
            writeFrame(socket,object("op","ack"));
        }
        if(current.remember)synchronized(this){if(!current.cancelled&&!blocked.containsKey(peer.id)){trusted.put(peer.id,peer);saveLists();}}
    }
    synchronized void confirm(String id,boolean remember)throws IOException{
        Pair p=pair;
        if(p==null||!p.id.equals(id)||p.code==null||p.confirmed||p.cancelled||System.currentTimeMillis()>=p.until)throw new IOException("验证已失效");
        writeFrame(p.socket,object("op","confirm"));
        p.remember=remember;p.confirmed=true;
    }
    synchronized void cancel(String id,boolean block){
        Pair p=pair;if(p==null||!p.id.equals(id))return;
        if(block){trusted.remove(p.peer.id);seen.remove(p.peer.id);blocked.put(p.peer.id,p.peer);saveLists();}
        cancelPair(p);
    }
    private void cancelPair(Pair p){
        if(p.cancelled)return;
        p.cancelled=true;
        closeInBackground(p.socket);
    }
    private void closeInBackground(Socket socket){
        try{scheduler.execute(()->closeSocket(socket));}
        catch(RejectedExecutionException ignored){/* Network shutdown closes the remaining sockets. */}
    }
    private void tunnel(SSLSocket socket,String peer,String grantId)throws Exception{
        Grant grant=grants.get(grantId);
        if(grant==null||!grant.peer.equals(peer)||!grant.share.valid.active())return;
        URL url=new URL(grant.share.url);
        try(Socket upstream=new Socket()){
            upstream.connect(new InetSocketAddress(url.getHost(),url.getPort()),3500);
            grant.share.associate.connected(upstream.getLocalPort(),peer,socket.getInetAddress().getHostAddress());
            writeFrame(socket,object("op","ready"));socket.setSoTimeout(0);
            Thread upload=new Thread(()->{try{copy(socket.getInputStream(),upstream.getOutputStream());}catch(IOException ignored){}finally{try{upstream.shutdownOutput();}catch(IOException ignored){}}},"LanShare-TLS-Upload");upload.start();
            copy(upstream.getInputStream(),socket.getOutputStream());
        }finally{closeSocket(socket);}
    }
    private static void copy(InputStream from,OutputStream to)throws IOException{
        byte[] buffer=new byte[32768];for(int count;(count=from.read(buffer))!=-1;)to.write(buffer,0,count);to.flush();
    }
    private static void closeSocket(Socket socket){try{socket.close();}catch(IOException ignored){}}
    private static void enableProtocols(SSLSocket socket){socket.setEnabledProtocols(protocols(socket.getSupportedProtocols()));}
    private static void enableProtocols(SSLServerSocket socket){socket.setEnabledProtocols(protocols(socket.getSupportedProtocols()));}
    private static String[] protocols(String[] supported){List<String> result=new ArrayList<>();for(String s:supported)if("TLSv1.2".equals(s)||"TLSv1.3".equals(s))result.add(s);return result.toArray(new String[0]);}
    private static void writeFrame(Socket socket,JSONObject value)throws IOException{
        byte[] data=bytes(value);synchronized(socket){DataOutputStream out=new DataOutputStream(socket.getOutputStream());out.writeInt(data.length);out.write(data);out.flush();}
    }
    private static JSONObject readFrame(Socket socket)throws Exception{
        DataInputStream in=new DataInputStream(socket.getInputStream());int size=in.readInt();if(size<2||size>16384)throw new IOException("Invalid frame");
        byte[] data=new byte[size];in.readFully(data);return new JSONObject(new String(data,StandardCharsets.UTF_8));
    }
    private static JSONObject object(Object... args){
        JSONObject result=new JSONObject();try{for(int i=0;i<args.length;i+=2)result.put((String)args[i],args[i+1]);return result;}catch(Exception e){throw new IllegalArgumentException(e);}
    }
    private static byte[] bytes(Object value){return value.toString().getBytes(StandardCharsets.UTF_8);}
    private static String encode(byte[] value){return Base64.encodeToString(value,Base64.NO_WRAP);}
    private static byte[] decode(String value){return Base64.decode(value,Base64.DEFAULT);}
    private static byte[] randomBytes(int size){byte[] value=new byte[size];RANDOM.nextBytes(value);return value;}
    private static String random(){return hexString(randomBytes(32));}
    private static boolean hex(String text){return text!=null&&text.matches("[a-f0-9]{64}");}
    private static String hexString(byte[] value){StringBuilder b=new StringBuilder();for(byte v:value)b.append(String.format(Locale.ROOT,"%02x",v&255));return b.toString();}
    private static byte[] digest(byte[] bytes)throws GeneralSecurityException{return MessageDigest.getInstance("SHA-256").digest(bytes);}
    private static String fingerprint(byte[] value)throws Exception{return hexString(digest(value));}
    private static String commit(String id,String nonce)throws Exception{return fingerprint(bytes("LanShare commit v1:"+id+":"+nonce));}
    private static String codeFor(String id,String first,String second,String one,String two)throws Exception{
        byte[] data=digest(bytes("LanShare pair v1:"+id+":"+first+":"+second+":"+one+":"+two));
        long value=((data[0]&255L)<<24)|((data[1]&255L)<<16)|((data[2]&255L)<<8)|(data[3]&255L);
        return String.format(Locale.ROOT,"%06d",value%1000000L);
    }
    private static X509Certificate certificate(byte[] data)throws Exception{
        X509Certificate cert=(X509Certificate)CertificateFactory.getInstance("X.509").generateCertificate(new ByteArrayInputStream(data));
        cert.checkValidity();cert.verify(cert.getPublicKey());
        if(!"EC".equals(cert.getPublicKey().getAlgorithm())||((java.security.interfaces.ECPublicKey)cert.getPublicKey()).getParams().getCurve().getField().getFieldSize()!=256)throw new GeneralSecurityException("Invalid device certificate");
        return cert;
    }
    private static final class Identity {
        final PrivateKey key;
        final X509Certificate cert;
        final String encoded,id;
        Identity(PrivateKey key,X509Certificate cert)throws Exception{this.key=key;this.cert=cert;encoded=encode(cert.getEncoded());id=fingerprint(cert.getEncoded());}
        static Identity load(SharedPreferences prefs)throws Exception{
            String saved=prefs.getString("identity-key",null),encoded=prefs.getString("identity-cert",null);
            if(saved!=null&&encoded!=null)return new Identity(KeyFactory.getInstance("EC").generatePrivate(new PKCS8EncodedKeySpec(decode(saved))),certificate(decode(encoded)));
            KeyPairGenerator generator=KeyPairGenerator.getInstance("EC");generator.initialize(new ECGenParameterSpec("secp256r1"),RANDOM);KeyPair pair=generator.generateKeyPair();
            byte[] alg=der(0x30,unhex("06082a8648ce3d040302"));
            byte[] name=der(0x30,der(0x31,der(0x30,unhex("0603550403"),der(0x0c,bytes("LanShare Device")))));
            Calendar now=Calendar.getInstance(TimeZone.getTimeZone("UTC"));now.add(Calendar.DAY_OF_YEAR,-1);Date from=now.getTime();now.add(Calendar.YEAR,20);
            byte[] tbs=der(0x30,der(0xa0,der(2,new byte[]{2})),der(2,concat(new byte[]{1},randomBytes(15))),alg,name,
                    der(0x30,time(from),time(now.getTime())),name,pair.getPublic().getEncoded());
            Signature signature=Signature.getInstance("SHA256withECDSA");signature.initSign(pair.getPrivate());signature.update(tbs);
            byte[] cert=der(0x30,tbs,alg,der(3,concat(new byte[]{0},signature.sign())));
            if(!prefs.edit().putString("identity-key",encode(pair.getPrivate().getEncoded())).putString("identity-cert",encode(cert)).commit())throw new IOException("无法保存设备身份");
            return new Identity(pair.getPrivate(),certificate(cert));
        }
        byte[] sign(byte[] data)throws Exception{Signature s=Signature.getInstance("SHA256withECDSA");s.initSign(key);s.update(data);return s.sign();}
        byte[] shared(String peer)throws Exception{KeyAgreement agreement=KeyAgreement.getInstance("ECDH");agreement.init(key);agreement.doPhase(certificate(decode(peer)).getPublicKey(),true);return digest(concat(bytes("LanShare discovery v1"),agreement.generateSecret()));}
        SSLContext context()throws Exception{
            KeyStore store=KeyStore.getInstance("PKCS12");store.load(null,null);char[] password=new char[0];
            store.setKeyEntry("device",key,password,new java.security.cert.Certificate[]{cert});
            KeyManagerFactory manager=KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());manager.init(store,password);
            X509TrustManager x509=new X509TrustManager(){
                private void verify(X509Certificate[] chain)throws java.security.cert.CertificateException{
                    try{if(chain==null||chain.length!=1)throw new GeneralSecurityException("Missing device certificate");certificate(chain[0].getEncoded());}
                    catch(Exception e){throw new java.security.cert.CertificateException(e);}
                }
                public void checkClientTrusted(X509Certificate[] chain,String auth)throws java.security.cert.CertificateException{verify(chain);}
                public void checkServerTrusted(X509Certificate[] chain,String auth)throws java.security.cert.CertificateException{verify(chain);}
                public X509Certificate[] getAcceptedIssuers(){return new X509Certificate[0];}
            };
            SSLContext context=SSLContext.getInstance("TLS");context.init(manager.getKeyManagers(),new TrustManager[]{x509},RANDOM);return context;
        }
        private static byte[] time(Date value){SimpleDateFormat format=new SimpleDateFormat("yyyyMMddHHmmss'Z'",Locale.ROOT);format.setTimeZone(TimeZone.getTimeZone("UTC"));return der(0x18,bytes(format.format(value)));}
        private static byte[] unhex(String text){byte[] result=new byte[text.length()/2];for(int i=0;i<result.length;i++)result[i]=(byte)Integer.parseInt(text.substring(i*2,i*2+2),16);return result;}
        private static byte[] concat(byte[]... items){int size=0;for(byte[] b:items)size+=b.length;byte[] result=new byte[size];int at=0;for(byte[] b:items){System.arraycopy(b,0,result,at,b.length);at+=b.length;}return result;}
        private static byte[] der(int tag,byte[]... items){byte[] value=concat(items);int size=value.length;byte[] length=size<128?new byte[]{(byte)size}:size<256?new byte[]{(byte)0x81,(byte)size}:new byte[]{(byte)0x82,(byte)(size>>8),(byte)size};return concat(new byte[]{(byte)tag},length,value);}
    }
    @Override public void close(){stopped=true;scheduler.shutdownNow();stopNetwork();workers.shutdownNow();}
}
