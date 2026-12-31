using System;
using System.IO;
using System.Linq;
using System.Globalization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;

namespace ProBoo {
    public class Editor:Glass {
        readonly Entry item;
        readonly bool note,habit;
        readonly DispatcherTimer debounce=new DispatcherTimer {Interval=TimeSpan.FromMilliseconds(460)};
        readonly TextBlock status=Txt("",12,Soft), warning=Txt("",13,Red);
        readonly TextBox title,body;
        readonly StackPanel options=Col(),dateRow=Row(),week=Row(),priority=Row();
        readonly Button pin,star;
        bool dirty,sticky,finished,pm;
        TextBox clock;
        Button ampm,alarm;
        public Editor(Controller host,Entry draft,bool stick):base(host) {
            item=draft;note=item.Kind==Kind.Notes;habit=item.Kind==Kind.Habits;
            sticky=stick || Db.Data.Find(item.Kind,item.Id)!=null;
            bool existing=Db.Data.Get(item.Id)!=null;
            Title=(existing?"Edit ":"New ")+Noun(item.Kind);
            Width=Math.Min(610,SystemParameters.WorkArea.Width-28);
            Height=Math.Min(note?636:692,SystemParameters.WorkArea.Height-24);
            MinWidth=Math.Min(508,Width);MinHeight=Math.Min(420,Height);
            ShowInTaskbar=false;
            var root=Ocean();Content=root;
            var page=Put(root,new DockPanel {Margin=new Thickness(25,20,25,22)});
            var top=Docked(page,Gap(new DockPanel(),0,0,0,20),Dock.Top);
            Docked(top,IconButton(CloseIcon,note?"Close and save":"Cancel",Close),Dock.Right);
            if(note) {
                star=Docked(top,IconButton(item.Star?StarOn:StarIcon,"Star note",()=>{
                    item.Star=!item.Star;star.Content=Ico(item.Star?StarOn:StarIcon,17,item.Star?"#FFDB95":Soft);Dirty();
                },item.Star?"#FFDB95":Soft),Dock.Right);
            }
            Drag(this,Put(top,new Border{Background=Paint(Clear),Child=Row(Ico(Glyph(item.Kind),20,Ink(item.Kind)),Gap(Txt(Title,23,White,true),10))}));
            var bottom=Docked(page,Gap(new DockPanel(),0,16),Dock.Bottom);
            Docked(bottom,Btn(note?"Done":"Save",Submit,Check,true,"Ctrl+S"),Dock.Right);
            pin=Docked(bottom,Btn("Stick on desktop",()=>{sticky=!sticky;PickColor(pin,sticky);Dirty();},PinIcon),Dock.Left);
            PickColor(pin,sticky);pin.ToolTip="Keep this item on the desktop";
            Put(bottom,Gap(status,11,0,8));
            warning.Visibility=Visibility.Collapsed;
            Docked(page,Gap(warning,0,10),Dock.Bottom);
            title=Input(note?"Note title":habit?"Habit name":"Task title",item.Title);title.FontSize=19;title.FontWeight=FontWeights.SemiBold;
            title.MaxLength=250;
            body=Input(note?"Write your note…":"Description (optional)",item.Body,true);
            body.FontSize=16;body.Padding=new Thickness(16);
            if(note) {
                Docked(page,Gap(title,0,0,0,14),Dock.Top);
                Docked(page,Gap(dateRow,0,0,0,16),Dock.Top);Dates();
                Put(page,body);
                title.TextChanged+=delegate {Dirty();};body.TextChanged+=delegate {Dirty();};
                debounce.Tick+=delegate {debounce.Stop();FlushNote();};
                Deactivated+=delegate { if(dirty) FlushNote(); };
            } else {
                var form=Col(title,Gap(body,0,14),Gap(options,0,18));
                body.Height=94;
                Put(page,Scroll(form));
                if(habit) {
                    Put(options,Txt("Repeat on",14,Soft,true));Put(options,Gap(week,0,9));Weekdays();
                } else {
                    Put(options,Txt("Priority",14,Soft,true));Put(options,Gap(priority,0,9));Priorities();
                }
                Put(options,Gap(Txt(habit?"Start date":"Due date",14,Soft,true),0,17));
                Put(options,Gap(dateRow,0,9));Dates();
                pm=item.Minutes>=720;
                clock=Input("9:00",((item.Minutes/60+11)%12+1)+":"+(item.Minutes%60).ToString("00"));
                clock.Width=96;clock.MaxLength=5;
                clock.TextChanged+=delegate {warning.Visibility=Visibility.Collapsed;};
                title.TextChanged+=delegate {warning.Visibility=Visibility.Collapsed;};
                ampm=Btn(pm?"PM":"AM",()=>{pm=!pm;ampm.Content=pm?"PM":"AM";});
                alarm=Btn("Remind me",()=>{item.Remind=!item.Remind; if(item.Remind) item.HasTime=true; Times();},Alarm);
                var time=Btn("Set time",()=>{item.HasTime=!item.HasTime;if(!item.HasTime)item.Remind=false;Times();},Clock);
                time.Tag="time";
                Put(options,Gap(Row(time,Gap(clock,11),Gap(ampm,8),Gap(alarm,14)),0,18));
                timeButton=time;Times();
                Put(options,Gap(Para(habit?"Get a reminder at the selected time on each scheduled day.":
                    "Task reminders arrive five minutes before the due time and again when due.",13),0,11));
                Put(options,Gap(Txt("Keep ProBoo running in the tray for reminders.",12,Dim),0,5));
            }
            Loaded+=delegate { if(note && existing) body.Focus();else title.Focus(); };
            PreviewKeyDown+=(s,e)=> {
                if(e.Key==Key.S && Keyboard.Modifiers==ModifierKeys.Control) {e.Handled=true;Submit();}
                if(e.Key==Key.Escape) {e.Handled=true;Close();}
            };
            Closing+=(s,a)=> {
                debounce.Stop();
                if(!note || finished || !dirty || Host.Quitting) return;
                if(!FlushNote() && MessageBox.Show("Discard unsaved changes and keep the last saved version?",
                    "Note not saved",MessageBoxButton.YesNo,MessageBoxImage.Warning,MessageBoxResult.No)!=MessageBoxResult.Yes)
                    a.Cancel=true;
            };
        }
        Button timeButton;
        void Times() {
            if(timeButton==null) return;
            bool enabled=habit || item.Dated;
            timeButton.IsEnabled=enabled;clock.IsEnabled=ampm.IsEnabled=enabled && item.HasTime;
            alarm.IsEnabled=enabled;PickColor(timeButton,enabled && item.HasTime);PickColor(alarm,enabled && item.Remind);
        }
        void Dates() {
            dateRow.Children.Clear();
            Button pick=null;
            pick=Btn(item.Dated||habit?item.Date.ToString("ddd, MMM d, yyyy"):"Add date",()=>Calendar(pick),DateIcon);
            Put(dateRow,pick);
            if(!habit && item.Dated)Put(dateRow,Gap(IconButton(CloseIcon,"Remove date",()=>{
                item.Dated=item.HasTime=item.Remind=false;Dates();Times();Dirty();
            }),7));
            if(!note) {
                Put(dateRow,Gap(Btn("Today",()=>ChooseDay(DateTime.Today)),10));
                Put(dateRow,Gap(Btn("Tomorrow",()=>ChooseDay(DateTime.Today.AddDays(1))),8));
            }
        }
        void ChooseDay(DateTime day) {item.Date=day.Date;item.Dated=true;Dates();Times();Dirty();}
        void Calendar(Button anchor) {
            var pop=new Popup {PlacementTarget=anchor,Placement=PlacementMode.Bottom,StaysOpen=false,AllowsTransparency=true,VerticalOffset=6};
            var view=Col();
            pop.Child=Rim(view,Paint("#FF11223D"),Paint("#617D9DCA"),18,14);
            var month=new DateTime(item.Date.Year,item.Date.Month,1);
            Action render=null;
            render=delegate {
                view.Children.Clear();
                var head=Put(view,new DockPanel());
                Docked(head,IconButton("\uE76B","Previous month",()=>{if(month.Year>1){month=month.AddMonths(-1);render();}}),Dock.Left);
                Docked(head,IconButton("\uE76C","Next month",()=>{if(month.Year<9999){month=month.AddMonths(1);render();}}),Dock.Right);
                Put(head,Txt(month.ToString("MMMM yyyy"),15,White,true)).HorizontalAlignment=HorizontalAlignment.Center;
                var grid=Put(view,new UniformGrid {Columns=7,Margin=new Thickness(0,9,0,0)});
                foreach(string label in new[]{"Mo","Tu","We","Th","Fr","Sa","Su"})
                    Put(grid,Txt(label,12,Soft,true)).HorizontalAlignment=HorizontalAlignment.Center;
                for(int i=0;i<((int)month.DayOfWeek+6)%7;i++) Put(grid,new Border());
                for(int i=1;i<=DateTime.DaysInMonth(month.Year,month.Month);i++) {
                    var day=new DateTime(month.Year,month.Month,i);
                    var b=Tab(i.ToString(),day==item.Date.Date,()=>{pop.IsOpen=false;ChooseDay(day);});
                    b.Width=37;b.Height=34;b.Padding=new Thickness(0);
                    if(day==DateTime.Today)b.BorderBrush=Paint(Mint);
                    Put(grid,b);
                }
                Put(view,Gap(Btn("Today",()=>{pop.IsOpen=false;ChooseDay(DateTime.Today);}),0,8));
            };
            render();pop.IsOpen=true;
        }
        void Priorities() {
            priority.Children.Clear();
            for(int i=0;i<3;i++) {
                int n=i;
                var b=Btn(new[]{"Low","Normal","High"}[i],()=>{item.Priority=n;Priorities();});
                PickColor(b,n==item.Priority);Put(priority,Gap(b,0,0,10));
            }
        }
        void Weekdays() {
            week.Children.Clear();
            for(int i=1;i<=7;i++) {
                int flag=1<<(i%7);
                var day=CultureInfo.CurrentCulture.DateTimeFormat.GetAbbreviatedDayName((DayOfWeek)(i%7));
                var b=Btn(day,()=>{item.Days^=flag;warning.Visibility=Visibility.Collapsed;Weekdays();});b.Padding=Pad(8,10);b.MinWidth=50;
                PickColor(b,(item.Days & flag)!=0);Put(week,Gap(b,0,0,8));
            }
        }
        void Dirty() {
            if(!note) return;
            dirty=true;status.Text="Saving…";warning.Visibility=Visibility.Collapsed;debounce.Stop();debounce.Start();
        }
        bool Warn(string message) {warning.Text=message;warning.Visibility=Visibility.Visible;status.Text="";return false;}
        bool Commit() {
            item.Title=title.Text.Trim();item.Body=body.Text;
            if(!note && item.Title=="")return Warn("Enter a "+Noun(item.Kind)+" name.");
            if(habit && item.Days==0) return Warn("Select at least one weekday.");
            if(!note && item.HasTime) {
                DateTime parsed;
                if(!DateTime.TryParseExact(clock.Text.Trim()+(pm?" PM":" AM"),new[]{"h:mm tt","hh:mm tt"},CultureInfo.InvariantCulture,DateTimeStyles.None,out parsed))
                    return Warn("Use a time like 9:30 and select AM or PM.");
                item.Minutes=parsed.Hour*60+parsed.Minute;
            }
            if(!Host.Try(()=>Db.Change(d=>{ d.Save(item); Controller.SetPin(d,item.Kind,item.Id,sticky); })))
                return Warn("Could not save. Please try again.");
            status.Text="Saved";dirty=false;warning.Visibility=Visibility.Collapsed;return true;
        }
        public bool FlushNote() {
            if(!note || !dirty || finished)return true;
            if(String.IsNullOrWhiteSpace(title.Text) && String.IsNullOrWhiteSpace(body.Text)) {
                status.Text="";
                return Db.Data.Get(item.Id)==null || Warn("This note is empty. Your previous version is safe.");
            }
            return Commit();
        }
        void Submit() {
            if(note && !dirty && Db.Data.Get(item.Id)==null && !String.IsNullOrWhiteSpace(item.Title)) dirty=true;
            if(note?!FlushNote():!Commit()) return;
            finished=true;Close();
        }
    }
    public class Preferences : Glass {
        const string StartupName="ProBoo Desktop.lnk";
        readonly string shortcut=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.Startup),StartupName);
        public Preferences(Controller host,Window owner):base(host) {
            Title="ProBoo settings";Owner=owner;ShowInTaskbar=false;WindowStartupLocation=WindowStartupLocation.CenterOwner;
            Width=492;Height=Math.Min(593,SystemParameters.WorkArea.Height-18);ResizeMode=ResizeMode.NoResize;
            var p=Col();var root=Ocean();Content=root;Put(root,Scroll(Gap(p,26,20,26,22)));
            var header=Put(p,new DockPanel());
            Docked(header,IconButton(CloseIcon,"Close",Close),Dock.Right);
            Drag(this,Put(header,Txt("Settings",25,White,true)));
            var launch=Btn("Start ProBoo when I sign in",()=>{},Widgets);
            Action display=delegate{
                bool enabled=File.Exists(shortcut);
                launch.Content=Row(Ico(enabled?Check:Add,16,Mint),Gap(Txt("Start ProBoo when I sign in",14,White,true),10));
                PickColor(launch,enabled);
            };
            display();
            launch.Click+=delegate {
                if(host.Testing)return;
                Host.Try(()=>{
                    if(File.Exists(shortcut)) File.Delete(shortcut);
                    else {
                        Type t=Type.GetTypeFromProgID("WScript.Shell",true);
                        dynamic shell=Activator.CreateInstance(t);
                        dynamic link=shell.CreateShortcut(shortcut);
                        link.TargetPath=System.Reflection.Assembly.GetExecutingAssembly().Location;
                        link.Arguments="--tray";link.Description="Restore ProBoo widgets and reminders";link.Save();
                    }
                });display();
            };
            Put(p,Gap(launch,0,24));
            Put(p,Gap(Para("Restore desktop widgets and reminders at sign-in. Keep the executable in the same folder when this is enabled.",13),0,11));
            Button daily=null;
            Action refreshDaily=()=>{
                daily.Content=Row(Ico(host.Db.Data.DailyAlerts?Check:Add,16,Mint),Gap(Txt("Daily motivation notifications",14,White,true),10));
                PickColor(daily,host.Db.Data.DailyAlerts);
                daily.ToolTip=host.Db.Data.DailyAlerts?"Turn off motivation reminders":"Turn on motivation reminders";
            };
            daily=Btn("Daily motivation notifications",()=>{host.Update(d=>d.DailyAlerts=!d.DailyAlerts);refreshDaily();});
            refreshDaily();Put(p,Gap(daily,0,18));
            Put(p,Gap(Para("A new reading at 8 AM and 8 PM. Keep ProBoo running in the tray to receive notifications.",13),0,8));
            Put(p,Gap(Txt("Your desktop",15,White,true),0,21));
            Put(p,Gap(Para("Drag the widget header to move it. Pull the lower-right corner to resize. The × button removes a widget and keeps its items.",13),0,8));
            Put(p,Gap(Btn("Show my widgets",()=>{
                Close();Host.Main.Hide();foreach(var w in Host.Windows.Values)w.Reveal();
            },Widgets),0,13)).IsEnabled=Host.Windows.Count>0;
            Put(p,Gap(Txt("Saved locally in %LOCALAPPDATA%\\ProBoo",13,Soft),0,23));
            Put(p,Gap(Para("Ctrl+N creates an item. Ctrl+F searches. Ctrl+1, 2 or 3 switches sections.",13),0,7));
            Put(p,Gap(Row(Txt("ProBoo for Windows  ·  6.1.0",12,Dim),Gap(Btn("Exit ProBoo",()=>{Close();Host.Exit();}),34)),0,24));
        }
    }
}
