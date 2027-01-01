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
[assembly:AssemblyVersion("6.3.0.0")]
[assembly:AssemblyFileVersion("6.3.0.0")]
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
                if(!first) {if(!args.Contains("--tray"))wake.Set(); return 0;}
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
                    new ChoiceDialog(null,"ProBoo could not open","Your saved files are in %LOCALAPPDATA%\\ProBoo.\n"+
                        ex.GetBaseException().Message,null,"Close",null,"\uE7BA",true).Run(null);
                    return 1;
                }
            }
        }
    }
    public class Controller : IDisposable {
        public readonly Store Db;
        public readonly bool Testing;
        public readonly BitmapImage Logo;
        public Workspace Main;
        internal Studio Desk;
        internal Learning Reader;
        readonly DispatcherTimer focusClock=new DispatcherTimer {Interval=TimeSpan.FromSeconds(1)};
        public Editor CurrentEditor { get; private set; }
        public readonly Dictionary<string, Sticky> Windows=new Dictionary<string, Sticky>();
        public bool Quitting {get;private set;}
        Forms.NotifyIcon tray;
        readonly DispatcherTimer timer=new DispatcherTimer { Interval=TimeSpan.FromSeconds(12) };
        readonly DispatcherTimer desktopTimer=new DispatcherTimer {Interval=TimeSpan.FromSeconds(1.3)};
        DateTime today=DateTime.Today;
        long slot=Library.Slot(DateTime.Now);
        internal Action<ChoiceDialog> OnDialog;
        internal GlassNotice Notice {get;private set;}
        internal QuickMenu Menu {get;private set;}
        readonly Queue<GlassNotice> notices=new Queue<GlassNotice>();
        bool warningOpen;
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
                tray.MouseClick+=(o,e)=> {
                    if(e.Button==Forms.MouseButtons.Left) Open(null);
                    else if(e.Button==Forms.MouseButtons.Right) ShowMenu();
                };
                tray.Visible=true;
                timer.Tick+=delegate { Pulse(); }; timer.Start();
                focusClock.Tick+=delegate {UpdateClock(DateTime.UtcNow);};
                desktopTimer.Tick+=delegate {
                    if(CurrentEditor!=null) return;
                    foreach(var w in Windows.Values)w.EnsureDesktop();
                };
            }
        }
        public void Start(bool trayOnly) {
            if(!trayOnly) Open(null);
            Refresh();
            if(!Testing) {
                if(Db.Recovered)Notify(new GlassNotice(this,"Workspace recovered","ProBoo restored the previous backup and kept a copy of the damaged file.",
                    "\uE777","Open ProBoo",()=>Open(null)));
                Pulse();
                if(trayOnly) Main.Dispatcher.BeginInvoke(new Action(RecordStartup),DispatcherPriority.ContextIdle);
            }
        }
        // Keep only the last sign-in result. No item titles, IDs, text or activity history.
        void RecordStartup() {
            if(Quitting)return;
            try {
                var file=Path.Combine(Path.GetDirectoryName(Db.PathName),"startup-status.txt");
                File.WriteAllLines(file,new[]{
                    "Version="+Assembly.GetExecutingAssembly().GetName().Version,
                    "StartedUtc="+DateTime.UtcNow.ToString("o"),
                    "WorkspaceVisible="+Main.IsVisible,
                    "WidgetsReady="+Windows.Values.Count(w=>w.IsLoaded && w.IsVisible),
                    "WidgetsSaved="+Db.Data.Pins.Count,
                    "RemindersRunning="+timer.IsEnabled
                });
            } catch(IOException){} catch(UnauthorizedAccessException){}
        }
        internal void OpenLearning() {
            if(FocusModal())return;
            if(Reader==null) {
                Reader=new Learning(this);
                Reader.Closed+=delegate {Reader=null;};
                if(Testing) {
                    Reader.WindowStartupLocation=WindowStartupLocation.Manual;
                    Reader.Left=-15000;Reader.Top=-15000;Reader.ShowActivated=false;Reader.ShowInTaskbar=false;
                }
                Reader.Show();
            }
            if(Reader.WindowState==WindowState.Minimized)Reader.WindowState=WindowState.Normal;
            if(!Testing)Reader.Activate();
        }
        internal void OpenStudio() {
            if(FocusModal())return;
            if(Desk==null) {
                Desk=new Studio(this);
                Desk.Closed+=delegate {Desk=null;};
                if(Testing) {
                    Desk.WindowStartupLocation=WindowStartupLocation.Manual;
                    Desk.Left=-15000;Desk.Top=-15000;Desk.ShowActivated=false;Desk.ShowInTaskbar=false;
                }
                Desk.Show();
            }
            if(Desk.WindowState==WindowState.Minimized)Desk.WindowState=WindowState.Normal;
            if(!Testing)Desk.Activate();
            UpdateClock(DateTime.UtcNow);
        }
        internal void BeginFocus(Entry task,int minutes,bool rest) {
            if(Db.Data.Focus!=null)return;
            Update(d=>{
                d.Focus=FocusBlock.Start(task,minutes,rest,DateTime.UtcNow);
                if(task!=null && !task.IsDone)d.Move(task.Id,1);
            });
        }
        internal void UpdateClock(DateTime utc) {
            var focus=Db.Data.Focus;
            focusClock.IsEnabled=!Testing && !Quitting && focus!=null && focus.PausedSeconds==0;
            int seconds=focus==null?0:focus.Remaining(utc);
            if(focus!=null && seconds==0) {
                focusClock.Stop();
                if(Try(()=>Db.Change(d=>d.FinishFocus(utc))) && utc-focus.UntilUtc<TimeSpan.FromMinutes(15)) {
                    var task=Db.Data.Get(focus.TaskId);
                    Action complete=null;
                    if(task!=null && !task.Deleted && !task.IsDone)complete=()=>Update(d=>d.Move(task.Id,2));
                    if(focus.Break)Notify(new GlassNotice(this,"Break complete","Ready for the next work session?","\uE916","Open board",OpenStudio));
                    else Notify(new GlassNotice(this,"Focus complete",focus.Title+"  ·  "+focus.Minutes+" min","\uE916",
                        "Take 5 min",()=>BeginFocus(null,5,true),"Mark done",complete));
                }
                return;
            }
            string clock=focus==null?"":String.Format("{0:00}:{1:00}",seconds/60,seconds%60);
            if(Main.IsVisible && Main.WindowState!=WindowState.Minimized)Main.UpdateClock(clock);
            if(Desk!=null)Desk.SetTime(clock);
            if(tray!=null)tray.Text=focus==null?"ProBoo":"ProBoo  ·  "+(focus.Break?"Break  ":"Focus  ")+clock;
        }
        void Pulse() {
            var now=DateTime.Now;
            // Align to the next minute while retaining a fallback check for sleep and clock changes.
            timer.Interval=TimeSpan.FromMilliseconds(Math.Min(12000,60075-now.Second*1000-now.Millisecond));
            Pulse(now);
        }
        internal void ShowMenu() {
            if(Menu!=null) {Menu.Activate();return;}
            if(FocusModal())return;
            Menu=new QuickMenu(this);Menu.Closed+=delegate{ Menu=null; };Menu.Show();
        }
        bool FocusModal(bool includeNote=false) {
            var dialog=Application.Current.Windows.OfType<ChoiceDialog>().FirstOrDefault(w=>w.IsVisible);
            Window modal=(Window)dialog??(Desk==null?null:(Window)Desk.Form)??(CurrentEditor!=null && (!CurrentEditor.IsNote || includeNote)?(Window)CurrentEditor:null)??(Window)Main.Shelf??Main.SettingsPanel;
            if(modal==null)return false;
            if(modal.WindowState==WindowState.Minimized)modal.WindowState=WindowState.Normal;
            if(!Testing)modal.Activate();
            return true;
        }
        internal void Notify(GlassNotice notice) {
            if(Quitting)return;
            notices.Enqueue(notice);PumpNotices();
        }
        bool ValidNotice(GlassNotice n) {
            if(n.Motivational)return Db.Data.DailyAlerts;
            if(n.ItemId==null)return true;
            var e=Db.Data.Get(n.ItemId);
            return e!=null && !e.Deleted && e.Remind && e.HasTime && e.Minutes==n.Minutes && e.Date==n.Date && !e.Complete(n.Occurrence) &&
                (!n.ForDay.HasValue || n.ForDay.Value==DateTime.Today);
        }
        void PumpNotices() {
            if(Quitting || Notice!=null)return;
            while(notices.Count>0) {
                var next=notices.Dequeue();
                if(!ValidNotice(next))continue;
                Notice=next;
                next.Closed+=delegate {Notice=null;if(!Quitting)Main.Dispatcher.BeginInvoke(new Action(PumpNotices));};
                next.Show();break;
            }
        }
        internal void Pulse(DateTime now) {
            if(now.Date!=today || Library.Slot(now)!=slot) {today=now.Date;slot=Library.Slot(now);Refresh();}
            if(Desk!=null && Desk.WindowState!=WindowState.Minimized)Desk.CheckReviewTime();
            // Re-evaluate pending items on each tick so edits and cancellations take effect.
            var next=Reminder.Pending(Db.Data,now).OrderBy(m=>m.Lead).FirstOrDefault();
            if(next==null) {
                if(Library.AlertDue(Db.Data,now) && Try(()=>Db.Change(d=>d.LastReading=Library.Slot(now)))) {
                    var reading=Library.Current(now);
                    Notify(new GlassNotice(this,"Daily motivation",reading.Display+"\n"+reading.Credit,Glass.Glyph(Kind.Motivation),
                        "Save as note",()=>EditItem(Kind.Notes,null,false,reading.Note(now))) {Motivational=true});
                }
                return;
            }
            if(!Try(()=>Db.Change(d=>{
                if(next.Lead) d.Get(next.Id).Early=next.Stamp; else d.Get(next.Id).Alert=next.Stamp;
            })))return;
            var item=Db.Data.Get(next.Id);
            int left=(int)Math.Ceiling((next.Due-now).TotalMinutes);
            string heading=next.Lead?"Task in "+left+(left==1?" minute":" minutes"):
                item.ReminderOnly?"Reminder":item.Kind==Kind.Tasks?"Task due":"Time for your habit";
            bool upcoming=item.Daily && next.Due.Date>now.Date;
            Notify(new GlassNotice(this,heading,item.Name+"  ·  "+item.TimeText,Glass.Glyph(item.Kind),upcoming?"Dismiss":"Mark done",()=>{
                if(upcoming)return;
                var current=Db.Data.Get(item.Id);
                if(current==null || current.Deleted || current.Complete(next.Due) ||
                    (current.Kind==Kind.Habits && DateTime.Today!=now.Date))return;
                Update(d=>d.Toggle(item.Id,now.Date));
            },"Edit",()=>EditItem(item.Kind,item.Id,false)) {
                ItemId=item.Id,Minutes=item.Minutes,Date=item.Date,Occurrence=next.Due,ForDay=item.Kind==Kind.Habits || item.Daily && !upcoming?(DateTime?)now.Date:null
            });
        }
        public void Open(Kind? kind) {
            if(FocusModal())return;
            if(kind.HasValue) Main.Switch(kind.Value);
            if(!Main.IsVisible) {Main.Refresh();Main.Show();}
            if(Main.WindowState==WindowState.Minimized) Main.WindowState=WindowState.Normal;
            UpdateClock(DateTime.UtcNow);
            if(!Testing)Main.Activate();
        }
        public void CloseMain() {
            if(CurrentEditor!=null && CurrentEditor.IsNote) {
                CurrentEditor.Close();if(CurrentEditor!=null)return;
            }
            if(Reader==null && Desk==null && Db.Data.Focus==null && !Db.Data.DailyAlerts && Db.Data.Pins.Count==0 && !Db.Data.Entries.Any(e=>!e.Deleted && e.Remind && (e.Daily || e.Kind==Kind.Habits || !e.IsDone))) {Exit();return;}
            Main.Hide();
        }
        internal void NewReminder(string title="",string details="") {
            var next=DateTime.Now.AddMinutes(10);
            EditItem(Kind.Tasks,null,false,new Entry{Kind=Kind.Tasks,Title=title,Body=details,ReminderOnly=true,
                HasTime=true,Remind=true,Dated=true,Daily=true,Date=next.Date,Minutes=next.Hour*60+next.Minute});
        }
        public void SaveReading() {
            var now=DateTime.Now;
            EditItem(Kind.Notes,null,false,Library.Current(now).Note(now));
        }
        public void EditItem(Kind kind,string id,bool sticky,Entry template=null,Window owner=null) {
            if(CurrentEditor!=null) {
                if(!CurrentEditor.IsNote || id==CurrentEditor.ItemId) {FocusModal(true);return;}
                CurrentEditor.Close();
                if(CurrentEditor!=null)return;
            }
            var source=id==null?template:Db.Data.Get(id);
            if(id!=null && (source==null || source.Deleted)) return;
            var draft=source==null ? new Entry {Kind=kind,Dated=kind==Kind.Tasks} : source.Copy();
            var editor=new Editor(this,draft,sticky);
            if(owner!=null) { editor.Owner=owner;editor.WindowStartupLocation=WindowStartupLocation.CenterOwner; }
            else if(kind!=Kind.Notes && Main.IsVisible && Main.IsActive && Main.WindowState!=WindowState.Minimized) {
                editor.Owner=Main;editor.WindowStartupLocation=WindowStartupLocation.CenterOwner;
            }
            CurrentEditor=editor;
            editor.Closed+=delegate {
                CurrentEditor=null;
                if(!Quitting && Main.IsVisible && Main.WindowState!=WindowState.Minimized) Main.Refresh();
            };
            if(Testing) {
                editor.WindowStartupLocation=WindowStartupLocation.Manual;
                editor.Left=-15000;editor.Top=-15000;editor.ShowActivated=false;
                editor.Show();
            } else if(kind==Kind.Notes)editor.Show();
            else editor.ShowDialog();
        }
        public bool Try(Action change,bool inline=false) {
            try {change();return true;}
            catch(Exception ex) {
                if(Testing)throw;
                if(!inline && !warningOpen && !Quitting) {
                    warningOpen=true;
                    try {
                        var owner=Application.Current.Windows.OfType<Window>().FirstOrDefault(w=>w.IsActive);
                        new ChoiceDialog(this,"Couldn’t save changes","Check that you have available disk space, then try again.\n"+
                            ex.GetBaseException().Message,null,"Got it",null,"\uE7BA",false).Run(owner);
                    } finally {warningOpen=false;}
                }
                return false;
            }
        }
        public void Update(Action<Collection> change) {Try(()=>Db.Change(change));}
        public void Remove(Entry e,Window owner) {
            if(CurrentEditor!=null && CurrentEditor.ItemId==e.Id){
                CurrentEditor.Close();if(CurrentEditor!=null)return;
            }
            var current=Db.Data.Get(e.Id);
            if(current==null || current.Deleted!=e.Deleted)return;
            string noun=Glass.Noun(e.Kind);
            string action=e.Deleted?"Delete permanently":"Move to Trash";
            string title=e.Deleted?"Delete "+noun+" forever?":"Move "+noun+" to Trash?";
            string message=e.Deleted?"This will permanently remove the "+noun+" from your workspace. This action cannot be undone.":
                "You can restore it from Trash in "+e.Kind+".";
            var pin=Db.Data.Find(e.Kind,e.Id);
            if(pin!=null)message+=" Its desktop widget will also be removed.";
            if(!new ChoiceDialog(this,title,message,current.Name,action,"Cancel","\uE74D",true).Run(owner))return;
            if(!Try(()=>Db.Change(d=>{if(e.Deleted)d.Purge(e.Id);else d.Trash(e.Id);})))return;
            if(e.Deleted) {
                if(Main.IsVisible)Main.Confirm("Permanently deleted",false);
                return;
            }
            Action undo=()=>{
                var removed=Db.Data.Get(e.Id);
                if(removed==null || !removed.Deleted)return;
                Update(d=>{d.Restore(e.Id);if(pin!=null && d.Find(e.Kind,e.Id)==null)d.Pins.Add(pin.Copy());});
            };
            if(owner==Main)Main.ShowUndo("Moved to Trash",undo);
            else Notify(new GlassNotice(this,"Moved to Trash",e.Name,Glass.Glyph(e.Kind),"Undo",undo));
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
            if(!Try(()=>Db.Change(d=>SetPin(d,kind,id,show))))return;
            if(CurrentEditor!=null && id==CurrentEditor.ItemId)CurrentEditor.SyncFlags();
            if(show && Main.IsVisible) Main.Confirm("Added to your desktop",true);
        }
        public void Refresh() {
            if(Quitting) return;
            if(Notice!=null && !ValidNotice(Notice))Notice.Close();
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
            if(Main.IsVisible && Main.WindowState!=WindowState.Minimized && (CurrentEditor==null || !CurrentEditor.Saving))Main.Refresh();
            if(Desk!=null && Desk.WindowState!=WindowState.Minimized && (CurrentEditor==null || !CurrentEditor.IsNote || !CurrentEditor.Saving))Desk.Refresh();
            UpdateClock(DateTime.UtcNow);
        }
        public void PrepareExit() {
            if(CurrentEditor!=null) CurrentEditor.FlushNote();
            Quitting=true;timer.Stop();desktopTimer.Stop();focusClock.Stop();
        }
        public void Exit() {
            if(CurrentEditor!=null && CurrentEditor.IsNote)CurrentEditor.Close();
            if(FocusModal(true))return;
            PrepareExit();Application.Current.Shutdown();
        }
        public void Dispose() {
            Quitting=true;timer.Stop();desktopTimer.Stop();focusClock.Stop();
            if(tray!=null) {
                tray.Visible=false;tray.Icon.Dispose();tray.Dispose();
            }
        }
    }
}
