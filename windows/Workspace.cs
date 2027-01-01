using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Threading;

namespace ProBoo {
    public class Workspace : Glass {
        public Kind Mode {get;private set;}
        internal RoutineShelf Shelf {get;private set;}
        internal Preferences SettingsPanel {get;private set;}
        readonly DockPanel main=new DockPanel();
        readonly StackPanel nav=Col(), pins=Col(), list=Col(), filters=Row();
        readonly TextBlock summary=Txt("",14,Soft), date=Txt("",14,Soft);
        readonly TextBox query=Input("Search notes");
        readonly DockPanel head=new DockPanel();
        readonly Border toast=Card(null,9);
        readonly DispatcherTimer toastClock=new DispatcherTimer {Interval=TimeSpan.FromSeconds(4)};
        readonly ScrollViewer scroll;
        readonly Button clearSearch,studio;
        internal void UpdateClock(string time) {
            studio.Content=Row(Ico("\uE943",14,Mint),Gap(Txt(time==""?"Projects & study":time+"  ·  Focus",13,White,true),7));
        }
        string filter="All";
        double lastWidth,lastHeight;
        public Workspace(Controller host):base(host) {
            Width=Math.Min(1150,SystemParameters.WorkArea.Width-32);
            Height=Math.Min(770,SystemParameters.WorkArea.Height-32);
            MinWidth=Math.Min(950,Width);MinHeight=Math.Min(590,Height);
            var root=Ocean(); Content=root;
            var frame=Put(root,new DockPanel());
            var side=new DockPanel {Margin=new Thickness(17,26,17,21)};
            Docked(frame,new Border {Width=222,Background=Fade("#6D121F3D","#83132138"),
                BorderThickness=new Thickness(0,0,1,0),BorderBrush=Paint("#20B3E0FF"),Child=side},Dock.Left);
            var brand=Row(new Image{Source=host.Logo,Width=43,Height=43},Gap(Txt("ProBoo",24,White,true),11));
            Docked(side,Gap(brand,8,0,0,26),Dock.Top); Drag(this,brand);
            Docked(side,Gap(Txt("WORKSPACE",11,Dim,true),14,0,0,13),Dock.Top);
            Docked(side,nav,Dock.Top);
            var pref=Btn("Settings",ShowSettings,Gear);
            pref.Background=pref.BorderBrush=Paint(Clear);
            Docked(side,Col(pref,Gap(Row(Txt("Made with",11,Dim),Gap(Ico("\uEB52",12,"#FF9EB9"),4,0,4),
                Txt("by Bansirajsinh",11,Dim)),9,9)),Dock.Bottom);
            var desktop=Col(Gap(Row(Ico(Widgets,16,Mint),Gap(Txt("Desktop widgets",14,White,true),8)),1,0,0,12),pins);
            Docked(side,Gap(Card(desktop,13),0,0,0,15),Dock.Bottom);
            Put(side,new Border());
            Put(frame,main);
            var bar=Docked(main,new DockPanel{Height=67,Margin=new Thickness(30,0,16,0)},Dock.Top);
            Docked(bar,Row(IconButton("\uE921","Minimize",()=>WindowState=WindowState.Minimized,Soft,38,13),
                IconButton("\uE922","Maximize or restore",()=>WindowState=WindowState==WindowState.Maximized?WindowState.Normal:WindowState.Maximized,Soft,38,13),
                IconButton(CloseIcon,"Close",Close,Soft,38,14)),Dock.Right);
            studio=Docked(bar,Gap(Btn("Projects & study",Host.OpenStudio),0,0,17),Dock.Right);
            studio.Padding=Pad(12,7);studio.ToolTip="Projects, focus, study cards and ML experiments   ·   Ctrl+4";
            UpdateClock("");
            var reminder=Docked(bar,Gap(Btn("New reminder",()=>Host.NewReminder(),Alarm),0,0,9),Dock.Right);
            reminder.Padding=Pad(11,7);reminder.ToolTip="Set a one-time or daily reminder   ·   Ctrl+R";
            var learn=Docked(bar,Gap(Btn("Learn",Host.OpenLearning,"\uE82D",false,"Python and machine learning   ·   Ctrl+5"),0,0,9),Dock.Right);
            learn.Padding=Pad(11,7);
            var calendar=new DockPanel();
            Docked(calendar,Gap(Ico(DateIcon,15,Soft),0,0,9),Dock.Left);Put(calendar,date);
            Drag(this,Put(bar,new Border{Background=Paint(Clear),Child=calendar}));
            Docked(main,Gap(head,30,12,30,23),Dock.Top);
            var tools=Docked(main,Gap(new DockPanel(),30,0,30,23),Dock.Top);
            var search=Docked(tools,new Grid{Width=223,Height=43},Dock.Right);
            query.FontSize=14;query.Padding=new Thickness(39,8,34,8);
            Put(search,query);
            var lens=Put(search,Gap(Ico("\uE721",15,Dim),14));lens.IsHitTestVisible=false;lens.HorizontalAlignment=HorizontalAlignment.Left;
            clearSearch=Put(search,Gap(IconButton(CloseIcon,"Clear search",()=>query.Clear(),Soft,31,12),0,0,4));
            clearSearch.HorizontalAlignment=HorizontalAlignment.Right;
            query.TextChanged+=delegate {RefreshItems();};
            Put(tools,filters);
            scroll=Scroll(list);
            Put(main,Gap(scroll,30,0,18,16));
            scroll.SizeChanged+=delegate { if(Math.Abs(scroll.ActualWidth-lastWidth)>2 || Math.Abs(scroll.ActualHeight-lastHeight)>2) {
                lastWidth=scroll.ActualWidth;lastHeight=scroll.ActualHeight;RefreshItems();
            } };
            toast.HorizontalAlignment=HorizontalAlignment.Center;toast.VerticalAlignment=VerticalAlignment.Bottom;
            toast.Background=Paint("#F91B3151");toast.Visibility=Visibility.Collapsed;
            Put(root,Gap(toast,0,0,0,24));
            toastClock.Tick+=delegate{toastClock.Stop();toast.Visibility=Visibility.Collapsed;};
            KeyDown+=Keys;
            Closing+=(o,a)=> {
                if(!Host.Quitting) {a.Cancel=true;Dispatcher.BeginInvoke(new Action(Host.CloseMain));}
            };
            StateChanged+=delegate {
                frame.Margin=WindowState==WindowState.Maximized?new Thickness(7):new Thickness(0);
                if(WindowState==WindowState.Minimized) {
                    if(Host.CurrentEditor!=null && Host.CurrentEditor.IsNote)Host.CurrentEditor.WindowState=WindowState.Minimized;
                } else Refresh();
            };
            Switch(Kind.Notes);
        }
        void Keys(object sender,KeyEventArgs args) {
            if(Keyboard.Modifiers==ModifierKeys.Control) {
                if(args.Key==Key.F) {query.Focus();query.SelectAll();}
                else if(args.Key==Key.N) New();
                else if(args.Key==Key.D4)Host.OpenStudio();
                else if(args.Key==Key.D5)Host.OpenLearning();
                else if(args.Key==Key.R)Host.NewReminder();
                else if(args.Key==Key.L) ShowLibrary();
                else if(args.Key==Key.D1 || args.Key==Key.D2 || args.Key==Key.D3) Switch((Kind)((int)args.Key-(int)Key.D1));
                else return;
                args.Handled=true;
            } else if(args.Key==Key.Escape && query.IsKeyboardFocusWithin) {query.Clear();Keyboard.ClearFocus();}
        }
        public void Switch(Kind kind) {
            toastClock.Stop();toast.Visibility=Visibility.Collapsed;
            bool changed=kind!=Mode;
            Mode=kind;filter=kind==Kind.Tasks?"Open":"All";
            query.Tag="Search "+kind.ToString().ToLowerInvariant();
            System.Windows.Automation.AutomationProperties.SetName(query,(string)query.Tag);query.Clear();
            scroll.ScrollToTop();Refresh();
            if(changed && IsVisible && !Host.Testing)Motion.Enter(main,7,185);
        }
        internal void ShowSettings() {
            if(SettingsPanel!=null){SettingsPanel.Activate();return;}
            SettingsPanel=new Preferences(Host,this);
            SettingsPanel.Closed+=delegate {SettingsPanel=null;};
            if(Host.Testing) {
                SettingsPanel.WindowStartupLocation=WindowStartupLocation.Manual;
                SettingsPanel.Left=-15000;SettingsPanel.Top=-15000;SettingsPanel.ShowActivated=false;
                SettingsPanel.Show();
            } else SettingsPanel.ShowDialog();
        }
        void ShowLibrary() { ShowLibrary(Mode,this); }
        internal void ShowLibrary(Kind kind,Window from) {
            if(Shelf!=null) {Shelf.Activate();return;}
            Shelf=new RoutineShelf(Host,kind) {Owner=from};
            if(from!=this)Shelf.WindowStartupLocation=WindowStartupLocation.CenterScreen;
            if(Host.Windows.Values.Any(w=>w.Topmost))Shelf.Topmost=true;
            Shelf.Closed+=delegate{Shelf=null;};
            if(Host.Testing) {
                Shelf.WindowStartupLocation=WindowStartupLocation.Manual;
                Shelf.Left=-15000;Shelf.Top=-15000;Shelf.ShowActivated=false;Shelf.Show();
            } else Shelf.ShowDialog();
        }
        void New() {
            filter=Mode==Kind.Tasks?"Open":"All";query.Clear();Refresh();
            Host.EditItem(Mode,null,false);scroll.ScrollToTop();
        }
        public void ShowUndo(string text,Action undo) {ShowBanner(text,"Undo",undo);}
        public void Confirm(string text,bool show) {
            ShowBanner(text,show?"Show widgets":null,()=>{Hide();foreach(var w in Host.Windows.Values)w.Reveal();});
        }
        void ShowBanner(string text,string label,Action click) {
            var banner=Row(Gap(Ico(Check,16,Mint),5),Gap(Txt(text,14,White,true),9,0,12));
            if(label!=null)Put(banner,Btn(label,()=>{
                toastClock.Stop();toast.Visibility=Visibility.Collapsed;click();
            }));
            toast.Child=banner;toast.Visibility=Visibility.Visible;toastClock.Stop();
            toastClock.Interval=TimeSpan.FromSeconds(label=="Undo"?8:4);
            toastClock.Start();
            if(!Host.Testing)Motion.Enter(toast,9,170);
        }
        public void Refresh() {
            nav.Children.Clear();pins.Children.Clear();
            date.Text=DateTime.Today.ToString("dddd, MMMM d");
            foreach(Kind value in Enum.GetValues(typeof(Kind))) {
                var kind=value;
                if(kind!=Kind.Motivation) {
                    bool active=kind==Mode;
                    var link=Btn(kind.ToString(),()=>Switch(kind));
                    link.Padding=Pad(13,14);link.HorizontalAlignment=HorizontalAlignment.Stretch;
                    link.HorizontalContentAlignment=HorizontalAlignment.Stretch;
                    link.BorderBrush=Paint(active?"#4B7FD5F2":Clear);
                    link.Background=active?Fade("#343DE5C1","#306688F7",15):Paint(Clear);
                    var row=new DockPanel();
                    int count=Db.Data.Entries.Count(e=>e.Kind==kind && !e.Deleted && (kind!=Kind.Tasks || !e.IsDone));
                    Docked(row,Txt(count.ToString(),13,active?Mint:Dim),Dock.Right);
                    Put(row,Row(Ico(Glyph(kind),18,active?Mint:Soft),Gap(Txt(kind.ToString(),15,active?Mint:White,true),12)));
                    link.Content=row;
                    Put(nav,Gap(link,0,0,0,7));
                }
                bool installed=Db.Data.Find(kind,"")!=null;
                var toggle=IconButton(installed?Check:Add,(installed?"Remove ":"Add ")+kind+" widget",()=>Host.TogglePin(kind,""),installed?Mint:White,30,14);
                toggle.Background=Paint(installed?"#2658DAA7":"#19FFFFFF");
                var line=Put(pins,Gap(new DockPanel(),0,3,0,2));
                Docked(line,toggle,Dock.Right);
                Put(line,Txt(kind.ToString(),14,Soft));
            }
            if (summary.Parent is Panel) ((Panel)summary.Parent).Children.Remove(summary);
            head.Children.Clear();
            Docked(head,Btn("New "+Noun(Mode),New,Add,true,"Ctrl+N"),Dock.Right);
            Docked(head,Gap(Btn("Routine library",ShowLibrary,"\uE8F1"),0,0,10),Dock.Right);
            Put(head,Col(Txt(Mode.ToString(),34,White,true),Gap(summary,0,6)));
            string[] opts=Mode==Kind.Tasks?new[]{"Open","Today","Completed","All","Trash"}:Mode==Kind.Notes?
                new[]{"All","Starred","Dated","Trash"}:new[]{"All","Today","Trash"};
            filters.Children.Clear();
            foreach(string text in opts) {
                string select=text;
                var b=Tab(text,filter==text,()=>{filter=select;scroll.ScrollToTop();Refresh();if(!Host.Testing)Motion.Enter(scroll,5,145);});
                b.Padding=Pad(Mode==Kind.Tasks?11:15,9);
                Put(filters,Gap(b,0,0,6));
            }
            RefreshItems();
        }
        void RefreshItems() {
            if(scroll==null) return;
            clearSearch.Visibility=query.Text.Length==0?Visibility.Hidden:Visibility.Visible;
            var all=Db.Data.Entries.Where(e=>!e.Deleted && e.Kind==Mode).ToList();
            var items=Db.Data.Browse(Mode,filter,query.Text,DateTime.Today).ToList();
            string count=all.Count+" "+(all.Count==1?Noun(Mode):Mode.ToString().ToLowerInvariant());
            summary.Text=filter=="Trash"?items.Count+" in Trash":query.Text!=""?items.Count+" results":
                Mode==Kind.Notes?count+"   ·   "+all.Count(e=>e.Star)+" starred":
                Mode==Kind.Tasks?all.Count(e=>!e.IsDone)+" open   ·   "+all.Count(e=>e.IsDone)+" completed":
                all.Count(e=>e.Scheduled(DateTime.Today) && e.Checked(DateTime.Today))+" of "+
                    all.Count(e=>e.Scheduled(DateTime.Today))+" completed today";
            list.Children.Clear();
            bool motivation=filter!="Trash" && query.Text=="";
            if(motivation)Put(list,Gap(Motivation(),0,0,12,15));
            if(items.Count==0) {
                var empty=Col();empty.HorizontalAlignment=HorizontalAlignment.Center;
                var disk=Rim(Ico(Glyph(Mode),33,Ink(Mode)),Fade("#3656C6DB","#202B407E"),Fade("#9DDDF5FF","#253F98C1"),30,21);
                disk.HorizontalAlignment=HorizontalAlignment.Center;
                Put(empty,disk);
                bool fresh=all.Count==0 && filter!="Trash" && query.Text=="";
                var label=Txt(fresh?"Create your first "+Noun(Mode):query.Text!=""?"No matches":filter=="Trash"?"Trash is empty":
                    filter=="Today"?"Nothing scheduled today":filter=="Open"?"All caught up":"Nothing here yet",23,White,true);
                Put(empty,Gap(label,0,22)).HorizontalAlignment=HorizontalAlignment.Center;
                var hint=Txt(fresh?"Pin it to your desktop to keep it in sight.":query.Text!=""?"Try another word or clear your search.":
                    filter=="Trash"?"Deleted items appear here until you remove them permanently.":"Choose another filter or add a new "+Noun(Mode)+".",14,Soft);
                Put(empty,Gap(hint,0,9)).HorizontalAlignment=HorizontalAlignment.Center;
                if(query.Text!="" || filter!="Trash") {
                    var create=query.Text!=""?Btn("Clear search",()=>query.Clear()):Btn("New "+Noun(Mode),New,Add);
                    Put(empty,Gap(create,0,24)).HorizontalAlignment=HorizontalAlignment.Center;
                }
                var pane=Card(empty,28);empty.VerticalAlignment=VerticalAlignment.Center;
                pane.Height=Math.Max(254,scroll.ActualHeight-(motivation?156:14));
                Put(list,Gap(pane,0,0,12));return;
            }
            if(Mode==Kind.Notes) {
                var wrap=Put(list,new WrapPanel());
                double space=scroll.ActualWidth>0?scroll.ActualWidth-20:830;
                int cols=Math.Max(1,(int)(space/284));
                foreach(var item in items) {
                    var card=Note(item);card.Width=Math.Floor(space/cols)-14;card.Height=226;
                    Put(wrap,Gap(card,0,0,14,15));
                }
            } else foreach(var item in items) Put(list,Gap(Plan(item),0,0,12,15));
        }
        Border Motivation() {
            var reading=Library.Current(DateTime.Now);
            bool pinned=Db.Data.Find(Kind.Motivation,"")!=null;
            var panel=new DockPanel();
            var tools=Row(IconButton("\uE710","Save reading as note",Host.SaveReading,White),
                IconButton(pinned?Pinned:PinIcon,pinned?"Remove motivation widget":"Pin daily motivation",
                    ()=>Host.TogglePin(Kind.Motivation,""),pinned?Mint:Soft));
            Docked(panel,Gap(tools,15),Dock.Right);
            var text=Put(panel,Col());
            Put(text,Row(Ico(Glyph(Kind.Motivation),15,Mint),Gap(Txt("Daily motivation",13,Mint,true),8)));
            var line=Put(text,Gap(Para(reading.Display,16,White),0,6));line.FontWeight=FontWeights.SemiBold;
            Put(text,Gap(Para(reading.Credit,12,Soft),0,5));
            return Rim(panel,Fade("#33407D86","#302F2453",15),Fade("#6970DAC6","#3840559F"),21,17);
        }
        StackPanel Tools(Entry e) {
            var tools=Row();
            if(e.Deleted) {
                Put(tools,Btn("Restore",()=>{if(Host.Try(()=>Db.Change(d=>d.Restore(e.Id))))Confirm("Restored to "+e.Kind,false);},Restore));
                Put(tools,IconButton(Del,"Delete permanently",()=>Host.Remove(e,this),Red));
                return tools;
            }
            if(e.Kind==Kind.Notes) Put(tools,IconButton(e.Star?StarOn:StarIcon,e.Star?"Remove star":"Star note",
                ()=>{Host.Update(d=>d.Get(e.Id).Star=!e.Star);
                        if(Host.CurrentEditor!=null && Host.CurrentEditor.ItemId==e.Id)Host.CurrentEditor.SyncFlags();},e.Star?"#FFDB95":Soft));
            bool pinned=Db.Data.Find(e.Kind,e.Id)!=null;
            Put(tools,IconButton(pinned?Pinned:PinIcon,pinned?"Remove desktop sticky":"Stick on desktop",()=>Host.TogglePin(e.Kind,e.Id),pinned?Mint:Soft));
            Put(tools,IconButton(Edit,"Edit "+Noun(e.Kind),()=>Host.EditItem(e.Kind,e.Id,false)));
            Put(tools,IconButton(Del,"Move to Trash",()=>Host.Remove(e,this)));
            return tools;
        }
        void MakeClickable(FrameworkElement panel,Entry e) {
            if(e.Deleted) return;
            panel.Cursor=Cursors.Hand;
            panel.MouseLeftButtonUp+=(s,a)=> {a.Handled=true;Host.EditItem(e.Kind,e.Id,false);};
        }
        Border Note(Entry e) {
            var p=new DockPanel();
            var bottom=Docked(p,new DockPanel(),Dock.Bottom);
            Docked(bottom,Tools(e),Dock.Right);
            Put(bottom,Ico(e.Dated?DateIcon:Glyph(e.Kind),17,Ink(e.Kind)));
            var body=Put(p,new DockPanel{Background=Paint(Clear)});
            MakeClickable(body,e);
            Docked(body,Gap(Txt(When(e),12,Lilac,true),0,0,0,11),Dock.Top);
            Docked(body,Gap(Txt(e.Name,19,White,true),0,0,0,8),Dock.Top);
            var excerpt=Para(String.IsNullOrWhiteSpace(e.Title)?e.Body.Trim().Split(new[]{'\n'},2).Skip(1).FirstOrDefault()??"":e.Body);
            excerpt.MaxHeight=83;excerpt.VerticalAlignment=VerticalAlignment.Top;
            Put(body,excerpt);
            return Card(p);
        }
        Border Plan(Entry e) {
            var panel=new DockPanel();
            bool habit=e.Kind==Kind.Habits, done=e.Complete(DateTime.Today);
            if(!e.Deleted) {
                var tick=Tick(done,()=>Host.Update(d=>d.Toggle(e.Id,DateTime.Today)),done?"Undo completion":habit?"Check in today":"Complete task");
                tick.IsEnabled=!habit ? !e.Daily || e.Date.Date<=DateTime.Today : e.Scheduled(DateTime.Today) || done;
                Docked(panel,Gap(tick,0,0,14),Dock.Left);
            }
            Docked(panel,Gap(Tools(e),12),Dock.Right);
            if(habit && !e.Deleted) {
                var week=Row();
                for(int j=6;j>=0;j--) {
                    var day=DateTime.Today.AddDays(-j);
                    bool hit=e.Checked(day);
                    var b=Btn(day.ToString("ddd").Substring(0,1),()=>Host.Update(d=>d.Toggle(e.Id,day)));
                    b.ToolTip=day.ToString("D");b.Width=28;b.Height=32;b.Padding=new Thickness();
                    b.FontSize=12;b.IsEnabled=hit || e.Scheduled(day);PickColor(b,hit);
                    if(day==DateTime.Today)b.BorderBrush=Paint(Mint);
                    Put(week,Gap(b,0,0,5));
                }
                Docked(panel,week,Dock.Right);
            }
            var body=Put(panel,new StackPanel { Background=Paint(Clear),VerticalAlignment=VerticalAlignment.Center });
            MakeClickable(body,e);
            var label=Put(body,Txt(e.Name,17,done?Soft:White,true));
            if(done && !habit)label.TextDecorations=TextDecorations.Strikethrough;
            if(!String.IsNullOrWhiteSpace(e.Body)) Put(body,Gap(Txt(e.Body.Replace("\r"," ").Replace("\n"," "),13,Soft),0,5));
            var meta=Put(body,Gap(new DockPanel(),0,10));
            bool late=!habit && e.Dated && !e.IsDone && e.Due<DateTime.Now;
            if(e.Remind) Docked(meta,Gap(Ico(Alarm,14,Soft),0,0,7),Dock.Left);
            if(habit) Docked(meta,Gap(Chip(e.Streak(DateTime.Today)+" day streak",Mint),0,0,9),Dock.Left);
            else Docked(meta,Gap(Chip(e.ReminderOnly?"Reminder":new[]{"Low","Normal","High"}[e.Priority],e.Priority==2?Red:Blue),0,0,9),Dock.Left);
            Put(meta,Txt((!habit && !String.IsNullOrWhiteSpace(e.Project)?e.Project+"   ·   ":"")+When(e),13,late?Red:Soft));
            return Card(panel);
        }
    }
}
