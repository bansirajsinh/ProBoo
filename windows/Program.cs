using System;
using System.IO;
using System.Linq;
using System.Collections.Generic;
using System.Reflection;
using System.Threading;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Threading;
using System.Windows.Markup;
using System.Windows.Media.Imaging;
using Forms=System.Windows.Forms;

[assembly:System.Runtime.CompilerServices.InternalsVisibleTo("ProBoo.Tests")]
[assembly:AssemblyTitle("ProBoo")]
[assembly:AssemblyDescription("Notes, tasks and habits for Windows")]
[assembly:AssemblyProduct("ProBoo")]
[assembly:AssemblyCompany("Bansirajsinh")]
[assembly:AssemblyVersion("6.1.0.0")]
[assembly:AssemblyFileVersion("6.1.0.0")]
namespace ProBoo {
    static class Program {
        public static Application BuildApp() {
            var app=new Application { ShutdownMode=ShutdownMode.OnExplicitShutdown };
            using(var stream=Assembly.GetExecutingAssembly().GetManifestResourceStream("Styles.xaml"))
                app.Resources=(ResourceDictionary) XamlReader.Load(stream);
            return app;
        }
        [STAThread] static int Main(string[] args) {
            bool first;
            using(var mutex=new Mutex(true,@"Local\ProBoo.Windows.6",out first))
            using(var wake=new EventWaitHandle(false,EventResetMode.AutoReset,@"Local\ProBoo.Windows.Open")) {
                if(!first) {wake.Set(); return 0;}
                try {
                    var app=BuildApp();
                    string folder=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"ProBoo");
                    using(var controller=new Controller(new Store(folder),false)) {
                        var handle=ThreadPool.RegisterWaitForSingleObject(wake,(o,timeout)=>
                            app.Dispatcher.BeginInvoke(new Action(()=>controller.Open(null))),null,-1,false);
                        controller.Start(args.Contains("--tray"));
                        app.SessionEnding+=delegate { controller.PrepareExit(); };
                        try { return app.Run(); } finally {handle.Unregister(null);}
                    }
                } catch (Exception ex) {
                    MessageBox.Show("ProBoo could not continue. Your saved files are in %LOCALAPPDATA%\\ProBoo.\n\n"+ex.GetBaseException().Message,
                        "ProBoo",MessageBoxButton.OK,MessageBoxImage.Error);return 1;
                }
            }
        }
    }
    public class Controller : IDisposable {
        public readonly Store Db;
        public readonly bool Testing;
        public readonly BitmapImage Logo;
        public Workspace Main;
        public Editor CurrentEditor { get; private set; }
        public readonly Dictionary<string, Sticky> Windows=new Dictionary<string, Sticky>();
        public bool Quitting {get;private set;}
        Forms.NotifyIcon tray;
        readonly DispatcherTimer timer=new DispatcherTimer { Interval=TimeSpan.FromSeconds(12) };
        readonly DispatcherTimer desktopTimer=new DispatcherTimer {Interval=TimeSpan.FromSeconds(1.3)};
        DateTime today=DateTime.Today;
        long slot=Library.Slot(DateTime.Now);
        string alertId;
        bool tipped;
        public Controller(Store db,bool testing) {
            Db=db;Testing=testing;
            Logo=new BitmapImage();
            using(var s=Assembly.GetExecutingAssembly().GetManifestResourceStream("Logo.png")) {
                Logo.BeginInit();Logo.StreamSource=s;Logo.CacheOption=BitmapCacheOption.OnLoad;Logo.EndInit();Logo.Freeze();
            }
            Main=new Workspace(this);Application.Current.MainWindow=Main;
            Db.Changed+=Refresh;
            if(!Testing) {
                tray=new Forms.NotifyIcon { Text="ProBoo", Icon=System.Drawing.Icon.ExtractAssociatedIcon(Assembly.GetExecutingAssembly().Location) };
                var menu=new Forms.ContextMenuStrip();
                menu.Items.Add("Open ProBoo",null,delegate { Open(null); });
                foreach(Kind k in new[]{Kind.Notes,Kind.Tasks,Kind.Habits}) {
                    var mode=k;
                    menu.Items.Add("New "+Glass.Noun(k),null,delegate { EditItem(mode,null,false); });
                }
                menu.Items.Add(new Forms.ToolStripSeparator());
                menu.Items.Add("Bring widgets forward",null,delegate { foreach(var w in Windows.Values) w.Reveal(); });
                menu.Items.Add("Exit ProBoo",null,delegate { Exit(); });
                tray.ContextMenuStrip=menu;
                tray.MouseClick+=(o,e)=> { if(e.Button==Forms.MouseButtons.Left) Open(null); };
                tray.BalloonTipClicked+=delegate {
                    var e=Db.Data.Get(alertId);
                    if(e!=null && !e.Deleted) EditItem(e.Kind,e.Id,false); else Open(null);
                };
                tray.Visible=true;
                timer.Tick+=delegate { Pulse(); }; timer.Start();
                desktopTimer.Tick+=delegate {
                    if(CurrentEditor!=null) return;
                    bool desktop=Sticky.DesktopIsActive();
                    foreach(var w in Windows.Values)w.DesktopChanged(desktop);
                };
            }
        }
        public void Start(bool trayOnly) {
            if(!trayOnly) Open(null);
            Refresh();
            if(!Testing) {
                if(Db.Recovered) MessageBox.Show("ProBoo recovered the last backup and kept the damaged file for inspection.","ProBoo");
                Pulse();
            }
        }
        void Pulse() {
            var now=DateTime.Now;
            if(now.Date!=today || Library.Slot(now)!=slot) {today=now.Date;slot=Library.Slot(now);Refresh();}
            // Re-evaluate pending items on each tick so edits and cancellations take effect.
            var next=Reminder.Pending(Db.Data,now).OrderBy(m=>m.Lead).FirstOrDefault();
            if(next==null) {
                if(Library.AlertDue(Db.Data,now) && Try(()=>Db.Change(d=>d.LastReading=Library.Slot(now)))) {
                    var reading=Library.Current(now);alertId=null;
                    tray.ShowBalloonTip(8000,"Daily motivation",reading.Display+"\n"+reading.Credit,Forms.ToolTipIcon.Info);
                }
                return;
            }
            if(!Try(()=>Db.Change(d=>{
                if(next.Lead) d.Get(next.Id).Early=next.Stamp; else d.Get(next.Id).Alert=next.Stamp;
            })))return;
            var item=Db.Data.Get(next.Id);
            alertId=item.Id;
            int left=(int)Math.Ceiling((item.Due-now).TotalMinutes);
            string heading=next.Lead?"Task in "+left+(left==1?" minute":" minutes"):
                item.Kind==Kind.Tasks?"Task due":"Time for your habit";
            tray.ShowBalloonTip(8000,heading,
                item.Name+"  ·  "+item.TimeText,Forms.ToolTipIcon.Info);
        }
        public void Open(Kind? kind) {
            if(CurrentEditor!=null) {CurrentEditor.Activate();return;}
            if(kind.HasValue) Main.Switch(kind.Value);
            if(!Main.IsVisible) {Main.Refresh();Main.Show();}
            if(Main.WindowState==WindowState.Minimized) Main.WindowState=WindowState.Normal;
            if(!Testing)Main.Activate();
        }
        public void CloseMain() {
            if(!Db.Data.DailyAlerts && Db.Data.Pins.Count==0 && !Db.Data.Entries.Any(e=>!e.Deleted && e.Remind && !e.Done)) {Exit();return;}
            Main.Hide();
            if(!Testing && !tipped) {
                tipped=true;
                tray.ShowBalloonTip(4000,"ProBoo is still running","Your widgets and reminders stay active. Use the tray icon to reopen or exit.",Forms.ToolTipIcon.Info);
            }
        }
        public void SaveReading() {
            var now=DateTime.Now;
            EditItem(Kind.Notes,null,false,Library.Current(now).Note(now));
        }
        public void EditItem(Kind kind,string id,bool sticky,Entry template=null,Window owner=null) {
            if(CurrentEditor!=null) {CurrentEditor.Activate();return;}
            var source=id==null?template:Db.Data.Get(id);
            if(id!=null && (source==null || source.Deleted)) return;
            var draft=source==null ? new Entry {Kind=kind,Dated=kind==Kind.Tasks} : source.Copy();
            var editor=new Editor(this,draft,sticky);
            if(owner!=null) { editor.Owner=owner;editor.WindowStartupLocation=WindowStartupLocation.CenterOwner; }
            else if(Main.IsVisible && Main.IsActive && Main.WindowState!=WindowState.Minimized) {
                editor.Owner=Main;editor.WindowStartupLocation=WindowStartupLocation.CenterOwner;
            }
            CurrentEditor=editor;
            editor.Closed+=delegate {CurrentEditor=null;};
            if(Testing) {
                editor.WindowStartupLocation=WindowStartupLocation.Manual;
                editor.Left=-15000;editor.Top=-15000;editor.ShowActivated=false;
                editor.Show();
            } else {
                if(Windows.Values.Any(w=>w.Topmost))editor.Topmost=true;
                editor.ShowDialog();
            }
        }
        public bool Try(Action change) {
            try { change();return true; }
            catch (Exception ex) {
                if(Testing) throw;
                MessageBox.Show("The change could not be saved. Please check the available disk space and retry.\n\n"+
                    ex.GetBaseException().Message,"ProBoo",MessageBoxButton.OK,MessageBoxImage.Warning);
                return false;
            }
        }
        public void Update(Action<Collection> change) {Try(()=>Db.Change(change));}
        internal Func<string,bool> ConfirmRemoval=message=>MessageBox.Show(message,"ProBoo",MessageBoxButton.YesNo,
            MessageBoxImage.Question,MessageBoxResult.No)==MessageBoxResult.Yes;
        public void Remove(Entry e) {
            var prompt=e.Deleted?"Delete this "+Glass.Noun(e.Kind)+" permanently?":"Move this "+Glass.Noun(e.Kind)+" to Trash?";
            if(!ConfirmRemoval(prompt+"\n\n"+e.Name)) return;
            Update(d=>{if(e.Deleted)d.Purge(e.Id);else d.Trash(e.Id);});
        }
        public static void SetPin(Collection d,Kind kind,string id,bool show) {
            var current=d.Find(kind,id);
            if(!show) {if(current!=null) d.Pins.Remove(current);return;}
            if(current!=null) return;
            var area=SystemParameters.WorkArea;
            int n=d.Pins.Count;
            double width=Math.Min(356,area.Width-28), height=kind==Kind.Motivation?268:id==""?380:310;
            int cols=Math.Max(1,(int)((area.Width-14)/(width+14)));
            int rows=Math.Max(1,(int)((area.Height-14)/(height+14)));
            // Reuse open desktop slots, including space freed by removing a different widget.
            var next=new Pin { Kind=kind, Item=id, W=width, H=height };
            for(int slot=0;slot<cols*rows;slot++) {
                next.X=area.Right-20-width-(slot%cols)*(width+14);
                next.Y=area.Top+20+(slot/cols)*(height+14);
                var bounds=new Rect(next.X,next.Y,width,height);
                if(!d.Pins.Any(p=>bounds.IntersectsWith(new Rect(p.X,p.Y,p.W,p.H)))) {
                    d.Pins.Add(next);return;
                }
            }
            double offset=24*(1+n/(cols*rows)%5);
            next.X=Math.Max(area.Left,area.Right-20-width-(n%cols)*(width+14)-offset);
            next.Y=Math.Min(area.Bottom-height,area.Top+20+((n/cols)%rows)*(height+14)+offset);
            d.Pins.Add(next);
        }
        public void TogglePin(Kind kind,string id) {
            bool show=Db.Data.Find(kind,id)==null;
            Update(d=>SetPin(d,kind,id,show));
            if(show && Main.IsVisible) Main.Confirm("Added to your desktop",true);
        }
        public void Refresh() {
            if(Quitting) return;
            foreach(var key in Windows.Keys.ToList()) if(!Db.Data.Pins.Any(p=>p.Key==key)) {
                var old=Windows[key];Windows.Remove(key);old.Dismiss();
            }
            foreach(var pin in Db.Data.Pins) {
                Sticky w;
                if(!Windows.TryGetValue(pin.Key,out w)) {
                    w=new Sticky(this,pin);Windows.Add(pin.Key,w);w.Show();
                }
                w.Refresh(pin);
            }
            desktopTimer.IsEnabled=!Testing && Windows.Values.Any(w=>!w.Topmost);
            if(Main.IsVisible)Main.Refresh();
        }
        public void PrepareExit() {
            if(CurrentEditor!=null) CurrentEditor.FlushNote();
            Quitting=true;timer.Stop();desktopTimer.Stop();
        }
        public void Exit() {
            if(CurrentEditor!=null) { CurrentEditor.Activate();return; }
            PrepareExit();Application.Current.Shutdown();
        }
        public void Dispose() {
            Quitting=true;timer.Stop();desktopTimer.Stop();
            if(tray!=null) {
                tray.Visible=false;tray.ContextMenuStrip.Dispose();tray.Icon.Dispose();tray.Dispose();
            }
        }
    }
}
