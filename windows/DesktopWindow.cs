using System;
using System.Drawing;
using System.IO;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

internal sealed class DesktopWindow : Form
{
    private readonly Uri address;
    private readonly StreamReader parent;
    private readonly WebView2 view = new WebView2();
    private readonly Label status = new Label();

    [STAThread]
    private static int Main()
    {
        using (var input = new StreamReader(Console.OpenStandardInput()))
        {
            Uri address;
            if (!Uri.TryCreate(input.ReadLine(), UriKind.Absolute, out address) ||
                address.Scheme != "http" || address.Host != "127.0.0.1") return 1;
            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            using (var window = new DesktopWindow(address, input)) Application.Run(window);
        }
        return 0;
    }

    private DesktopWindow(Uri address, StreamReader parent)
    {
        this.address = address;
        this.parent = parent;
        Text = "局域网分享";
        StartPosition = FormStartPosition.CenterScreen;
        ClientSize = new Size(1180, 790);
        MinimumSize = new Size(760, 580);
        AutoScaleMode = AutoScaleMode.Dpi;
        BackColor = Color.FromArgb(234, 240, 248);
        Icon = System.Drawing.Icon.ExtractAssociatedIcon(Application.ExecutablePath);
        status.Dock = DockStyle.Fill;
        status.TextAlign = ContentAlignment.MiddleCenter;
        status.ForeColor = Color.FromArgb(20, 39, 65);
        status.Font = new Font("Microsoft YaHei UI", 12);
        status.Text = "正在打开局域网分享…";
        view.Dock = DockStyle.Fill;
        view.Visible = false;
        Controls.Add(view);
        Controls.Add(status);
        Shown += Initialize;
    }

    private async void Initialize(object sender, EventArgs args)
    {
        WatchParent();
        try
        {
            var data = Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                "LanShare", "WebView2");
            var environment = await CoreWebView2Environment.CreateAsync(null, data);
            if (IsDisposed) return;
            await view.EnsureCoreWebView2Async(environment);
            if (IsDisposed) return;
            var browser = view.CoreWebView2;
            browser.Settings.AreDevToolsEnabled = false;
            browser.Settings.AreDefaultContextMenusEnabled = false;
            browser.Settings.IsStatusBarEnabled = false;
            browser.Settings.AreBrowserAcceleratorKeysEnabled = false;
            browser.NavigationStarting += delegate(object source, CoreWebView2NavigationStartingEventArgs e)
            {
                Uri target;
                e.Cancel = !Uri.TryCreate(e.Uri, UriKind.Absolute, out target) ||
                    target.Scheme != address.Scheme || target.Host != address.Host || target.Port != address.Port;
            };
            browser.NewWindowRequested += delegate(object source, CoreWebView2NewWindowRequestedEventArgs e) { e.Handled = true; };
            browser.NavigationCompleted += delegate(object source, CoreWebView2NavigationCompletedEventArgs e)
            {
                if (e.IsSuccess) { status.Visible = false; view.Visible = true; view.Focus(); }
                else ShowError("无法打开分享页面。请关闭程序后重新启动。");
            };
            browser.ProcessFailed += delegate { ShowError("页面运行异常。请关闭程序后重新启动。"); };
            browser.Navigate(address.AbsoluteUri);
        }
        catch (WebView2RuntimeNotFoundException)
        {
            ShowError("缺少 Microsoft Edge WebView2 运行时。请安装后重新打开局域网分享。");
        }
        catch (Exception)
        {
            ShowError("局域网分享启动失败。请关闭程序后重新启动。");
        }
    }

    private async void WatchParent()
    {
        try { await Task.Run(() => parent.ReadToEnd()); }
        catch (IOException) { }
        if (!IsDisposed) Close();
    }

    private void ShowError(string message)
    {
        if (IsDisposed) return;
        view.Visible = false;
        status.Text = message;
        status.Visible = true;
        status.BringToFront();
    }
}
