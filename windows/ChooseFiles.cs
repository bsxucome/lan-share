using System;
using System.Diagnostics;
using System.Drawing;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Web.Script.Serialization;
using System.Windows.Forms;
using Microsoft.Win32;

internal static class ChooseFiles
{
    [DllImport("ole32.dll")]
    private static extern int CoInitializeEx(IntPtr reserved, uint mode);

    [DllImport("ole32.dll")]
    private static extern void CoUninitialize();

    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern int SHParseDisplayName(string path, IntPtr context, out IntPtr item, uint attributes, IntPtr result);

    [DllImport("shell32.dll")]
    private static extern int SHOpenFolderAndSelectItems(IntPtr item, uint count, IntPtr items, uint flags);

    [STAThread]
    private static int Main(string[] args)
    {
        try
        {
            if ((args.Length == 4 || args.Length == 5) && args[0] == "--update") return InstallUpdate(args);
            if (args.Length == 2)
            {
                if (args[0] == "--folder")
                {
                    if (!Directory.Exists(args[1])) throw new DirectoryNotFoundException(args[1]);
                    using (Process.Start(new ProcessStartInfo(args[1]) { UseShellExecute = true, Verb = "open" })) {}
                    return 0;
                }
                if (args[0] == "--reveal")
                {
                    RevealFile(args[1]);
                    return 0;
                }
            }
            if (args.Length != 0) throw new ArgumentException("Unsupported shell action");

            Application.EnableVisualStyles();
            Application.SetCompatibleTextRenderingDefault(false);
            using (var owner = new Form())
            using (var picker = new OpenFileDialog())
            {
                owner.Text = "局域网分享 · 从磁盘选择";
                owner.FormBorderStyle = FormBorderStyle.FixedDialog;
                owner.ShowInTaskbar = true;
                owner.StartPosition = FormStartPosition.CenterScreen;
                owner.ClientSize = new Size(380, 85);
                owner.MinimizeBox = false;
                owner.MaximizeBox = false;
                owner.TopMost = true;
                owner.Controls.Add(new Label
                {
                    Text = "请选择要发送的文件",
                    TextAlign = ContentAlignment.MiddleCenter,
                    Dock = DockStyle.Fill
                });

                picker.Title = "局域网分享 · 选择文件";
                picker.Filter = "所有文件 (*.*)|*.*";
                picker.Multiselect = true;
                picker.CheckFileExists = true;
                picker.RestoreDirectory = true;

                string[] files = new string[0];
                Exception dialogError = null;
                owner.Shown += delegate
                {
                    owner.BeginInvoke(new Action(delegate
                    {
                        try
                        {
                            owner.Activate();
                            if (picker.ShowDialog(owner) == DialogResult.OK) files = picker.FileNames;
                        }
                        catch (Exception error)
                        {
                            dialogError = error;
                        }
                        finally
                        {
                            owner.Close();
                        }
                    }));
                };
                Application.Run(owner);
                if (dialogError != null) throw dialogError;
                using (var output = new StreamWriter(Console.OpenStandardOutput(),new UTF8Encoding(false)))
                {
                    output.WriteLine(new JavaScriptSerializer().Serialize(files));
                }
            }
            return 0;
        }
        catch (Exception error)
        {
            Console.Error.WriteLine(error.Message);
            return 1;
        }
    }

    private static int InstallUpdate(string[] args)
    {
        string installer = args[2];
        string running = null;
        string installed = null;
        bool parentExited = false;
        try
        {
            // The installed application always has this filename. A standalone release
            // keeps its original behavior and upgrades the registered installation.
            if (args.Length == 5) running = Path.GetFullPath(args[4]);
            int pid = Int32.Parse(args[1]);
            try
            {
                using (Process parent = Process.GetProcessById(pid))
                    if (!parent.WaitForExit(30000)) throw new IOException("程序尚未关闭");
            }
            catch (ArgumentException) { }
            parentExited = true;
            string directory = UpdateInstallDirectory(running);
            installed = Path.Combine(directory, "LanShare.exe");
            using (Process setup = Process.Start(new ProcessStartInfo(installer,
                "/VERYSILENT /SUPPRESSMSGBOXES /NORESTART " + SetupDirectoryArgument(directory)) { UseShellExecute = false, CreateNoWindow = true }))
            {
                setup.WaitForExit();
                if (setup.ExitCode != 0) throw new IOException("安装程序返回 " + setup.ExitCode);
            }
            if (!File.Exists(installed) || FileVersionInfo.GetVersionInfo(installed).ProductVersion != args[3])
                throw new IOException("安装版本验证失败");
            RestartApplication(installed);
            return 0;
        }
        catch (Exception error)
        {
            MessageBox.Show("更新未完成。" + error.Message, "局域网分享", MessageBoxButtons.OK, MessageBoxIcon.Warning);
            if (parentExited)
            {
                if (File.Exists(running)) RestartApplication(running);
                else if (File.Exists(installed)) RestartApplication(installed);
            }
            return 1;
        }
        finally { try { File.Delete(installer); } catch (IOException) { } }
    }

    private static string UpdateInstallDirectory(string running)
    {
        if (running != null && String.Equals(Path.GetFileName(running), "LanShare.exe", StringComparison.OrdinalIgnoreCase))
            return Path.GetDirectoryName(running);

        // Portable copies can still install or update the registered Windows edition.
        using (RegistryKey user = RegistryKey.OpenBaseKey(RegistryHive.CurrentUser, RegistryView.Registry64))
        using (RegistryKey key = user.OpenSubKey(@"Software\Microsoft\Windows\CurrentVersion\Uninstall\LanShare.Local.Windows_is1"))
        {
            string previous = key == null ? null : key.GetValue("InstallLocation") as string;
            if (!String.IsNullOrWhiteSpace(previous)) return Path.GetFullPath(previous);
        }
        return Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Programs", "LanShare");
    }

    private static string SetupDirectoryArgument(string directory)
    {
        // An installed path may contain spaces, Unicode and a trailing backslash.
        string full = Path.GetFullPath(directory);
        if (full.Length > Path.GetPathRoot(full).Length) full = full.TrimEnd('\\', '/');
        int trailing = full.Length - full.TrimEnd('\\').Length;
        return "/DIR=\"" + full + new string('\\', trailing) + "\"";
    }

    private static void RestartApplication(string executable)
    {
        Process.Start(new ProcessStartInfo(executable) { UseShellExecute = true, WorkingDirectory = Path.GetDirectoryName(executable) });
    }

    private static void RevealFile(string path)
    {
        if (!File.Exists(path)) throw new FileNotFoundException("Received file is unavailable", path);
        Marshal.ThrowExceptionForHR(CoInitializeEx(IntPtr.Zero, 2));
        try
        {
            IntPtr item;
            Marshal.ThrowExceptionForHR(SHParseDisplayName(path, IntPtr.Zero, out item, 0, IntPtr.Zero));
            try
            {
                Marshal.ThrowExceptionForHR(SHOpenFolderAndSelectItems(item, 0, IntPtr.Zero, 0));
            }
            finally
            {
                Marshal.FreeCoTaskMem(item);
            }
        }
        finally
        {
            CoUninitialize();
        }
    }
}
