using System;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Windows.Forms;

[assembly: AssemblyTitle("SmartTube")]
[assembly: AssemblyProduct("SmartTube Bilibili")]
[assembly: AssemblyVersion("33.4.21.0")]
[assembly: AssemblyInformationalVersion("33.4.21")]

internal static class Launcher
{
    [STAThread]
    private static int Main(string[] args)
    {
        string root = AppDomain.CurrentDomain.BaseDirectory;
        string java = Path.Combine(root, "runtime", "bin", "java.exe");
        string app = Path.Combine(root, "app");
        try
        {
            if (!File.Exists(java) || !File.Exists(Path.Combine(app, "SmartTube.jar")))
                throw new FileNotFoundException();
            string options = "-Dfile.encoding=UTF-8 -Xmx512m -XX:MaxDirectMemorySize=256m " +
                "-cp \"*\" com.liskovsoft.bilibili.MainKt";
            if (args.Length != 0 && args[0].Length <= 2048 && args[0].IndexOfAny(new[] {'"', '\\', '\n', '\r'}) == -1)
                options += " \"" + args[0] + "\"";
            var start = new ProcessStartInfo(java, options) { UseShellExecute = false, CreateNoWindow = true, WorkingDirectory = app };
            using (var player = Process.Start(start))
            {
                if (player == null) throw new InvalidOperationException();
                if (!player.WaitForExit(1500) || player.ExitCode == 0) return 0;
                throw new InvalidOperationException();
            }
        }
        catch (Exception error)
        {
            MessageBox.Show("無法啟動 SmartTube，請完整解壓縮 ZIP 或重新安裝 Windows x64 版。\n" +
                error.GetType().Name, "SmartTube", MessageBoxButtons.OK, MessageBoxIcon.Error);
            return 1;
        }
    }
}
