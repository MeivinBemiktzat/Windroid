// Engine test: a .NET program (WinForms + Hebrew text), runs on Wine Mono.
using System;
using System.IO;
using System.Windows.Forms;
class WdDotNet {
    [STAThread]
    static int Main(string[] args) {
        var form = new Form { Text = "שלום .NET", Width = 400, Height = 200 };
        form.Controls.Add(new Label { Text = "תוכנת .NET בעברית", AutoSize = true, Left = 20, Top = 20 });
        form.Shown += (s, e) => {
            File.WriteAllText("C:\\wddotnet.log", "PASS dotnet.winforms " + Environment.Version + "\r\n");
            var t = new Timer { Interval = 1500 };
            t.Tick += (s2, e2) => form.Close();
            t.Start();
        };
        Application.Run(form);
        return 0;
    }
}
