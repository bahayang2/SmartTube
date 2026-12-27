using System;
using System.Collections.Generic;
using System.Drawing;
using System.Globalization;
using System.IO;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading.Tasks;
using System.Windows.Forms;
using Microsoft.Web.WebView2.Core;
using Microsoft.Web.WebView2.WinForms;

internal sealed class LoginWindow : Form
{
    private const string Login = "https://passport.bilibili.com/login?gourl=https%3A%2F%2Fwww.bilibili.com%2F";
    private const string Session = "https://api.bilibili.com/x/web-interface/nav";
    private readonly WebView2 browser = new WebView2();
    private readonly Label status = new Label();
    private readonly Button confirm = new Button();
    private readonly Timer timer = new Timer();
    private bool checking;
    private bool finished;

    [DllImport("user32.dll")]
    private static extern bool SetProcessDPIAware();

    [STAThread]
    private static int Main()
    {
        if (!Console.IsOutputRedirected || !Console.IsInputRedirected || Console.ReadLine() != "SmartTube-SignIn")
            return 2;
        SetProcessDPIAware();
        Application.EnableVisualStyles();
        Application.SetCompatibleTextRenderingDefault(false);
        using (LoginWindow window = new LoginWindow())
        {
            Application.Run(window);
            return window.finished ? 0 : 1;
        }
    }

    private LoginWindow()
    {
        Text = "SmartTube · Bilibili 官方登入";
        StartPosition = FormStartPosition.CenterScreen;
        Size working = Screen.PrimaryScreen.WorkingArea.Size;
        Size = new Size(Math.Min(1120, working.Width), Math.Min(760, working.Height));
        MinimumSize = new Size(660, 460);
        Font = new Font("Microsoft JhengHei UI", 10F);
        BackColor = Color.White;
        Panel footer = new Panel { Dock = DockStyle.Bottom, Height = 56, Padding = new Padding(12, 8, 12, 8) };
        confirm.Text = "我已登入";
        confirm.Dock = DockStyle.Right;
        confirm.Width = 128;
        confirm.Enabled = false;
        confirm.Click += async delegate { await CheckSession(true); };
        Button retry = new Button { Text = "重新載入", Dock = DockStyle.Right, Width = 108 };
        retry.Click += delegate { if (browser.CoreWebView2 != null) browser.CoreWebView2.Navigate(Login); };
        status.Dock = DockStyle.Fill;
        status.TextAlign = ContentAlignment.MiddleLeft;
        status.AutoEllipsis = true;
        status.Text = "正在啟動獨立登入視窗…";
        footer.Controls.Add(status);
        footer.Controls.Add(retry);
        footer.Controls.Add(confirm);
        browser.Dock = DockStyle.Fill;
        Controls.Add(browser);
        Controls.Add(footer);
        timer.Interval = 1200;
        timer.Tick += async delegate { await CheckSession(false); };
        FormClosed += delegate { timer.Dispose(); };
        Shown += async delegate { await OpenLogin(); };
    }

    private static bool Allowed(string value)
    {
        Uri uri;
        if (!Uri.TryCreate(value, UriKind.Absolute, out uri) || uri.Scheme != "https" || uri.Port != 443 ||
            uri.UserInfo != "") return false;
        if (uri.Host == "passport.bilibili.com" || uri.Host == "account.bilibili.com") return true;
        return (uri.Host == "www.bilibili.com" || uri.Host == "m.bilibili.com") &&
            (uri.AbsolutePath == "/" || uri.AbsolutePath.StartsWith("/protocal/", StringComparison.Ordinal) ||
            uri.AbsolutePath.StartsWith("/blackboard/", StringComparison.Ordinal));
    }

    private async Task OpenLogin()
    {
        try
        {
            browser.CreationProperties = new CoreWebView2CreationProperties {
                UserDataFolder = Environment.GetEnvironmentVariable("SMARTTUBE_LOGIN_PROFILE"), IsInPrivateModeEnabled = true,
                Language = "zh-TW"
            };
            await browser.EnsureCoreWebView2Async(null);
            if (IsDisposed) return;
            var core = browser.CoreWebView2;
            core.Settings.AreDevToolsEnabled = false;
            core.Settings.AreHostObjectsAllowed = false;
            core.Settings.IsWebMessageEnabled = false;
            core.Settings.IsPasswordAutosaveEnabled = false;
            core.Settings.IsGeneralAutofillEnabled = false;
            core.Settings.AreDefaultContextMenusEnabled = false;
            core.NewWindowRequested += (sender, args) => {
                args.Handled = true;
                if (Allowed(args.Uri)) core.Navigate(args.Uri);
            };
            core.DownloadStarting += (sender, args) => { args.Cancel = true; };
            core.PermissionRequested += (sender, args) => { args.State = CoreWebView2PermissionState.Deny; };
            core.NavigationStarting += (sender, args) => {
                if (!Allowed(args.Uri)) args.Cancel = true;
            };
            core.NavigationCompleted += (sender, args) => {
                status.Text = args.IsSuccess ? "請在 Bilibili 官網使用密碼或簡訊驗證碼登入，完成後視窗會自動關閉。" :
                    "網頁載入失敗，請重新載入或檢查網路。";
            };
            core.Navigate(Login);
            confirm.Enabled = true;
            timer.Start();
            await Task.Run(() => Console.ReadLine());
            if (!IsDisposed && !finished) Close();
        }
        catch (Exception)
        {
            if (!IsDisposed) status.Text = "無法啟動 Microsoft Edge WebView2，請安裝或修復 WebView2 Runtime。";
        }
    }

    private async Task CheckSession(bool requested)
    {
        if (checking || finished || IsDisposed) return;
        checking = true;
        try
        {
            var cookies = await browser.CoreWebView2.CookieManager.GetCookiesAsync(Session);
            if (IsDisposed || finished) return;
            Dictionary<string, string> fields = new Dictionary<string, string>();
            foreach (var cookie in cookies)
            {
                if (cookie.Name != "SESSDATA" && cookie.Name != "bili_jct" && cookie.Name != "DedeUserID") continue;
                if (cookie.Domain != ".bilibili.com" || cookie.Path != "/" || cookie.Value.Length > 4096 ||
                    cookie.Value.IndexOfAny(new[] {'\r', '\n', ';'}) >= 0 || fields.ContainsKey(cookie.Name)) continue;
                string expires = cookie.IsSession ? "" : "; Expires=" + cookie.Expires.ToUniversalTime().ToString("R", CultureInfo.InvariantCulture);
                fields.Add(cookie.Name, cookie.Name + "=" + cookie.Value + "; Domain=.bilibili.com; Path=/; Secure" + expires);
            }
            if (fields.Count != 3)
            {
                if (requested) status.Text = "尚未取得完整登入狀態，請完成官網驗證。";
                return;
            }
            timer.Stop();
            using (var output = new StreamWriter(Console.OpenStandardOutput(), new UTF8Encoding(false)))
            {
                foreach (string header in fields.Values) output.WriteLine(header);
            }
            finished = true;
            Close();
        }
        catch (Exception)
        {
            if (!IsDisposed) status.Text = "無法讀取登入狀態，請關閉視窗後重試。";
        }
        finally { checking = false; }
    }
}
