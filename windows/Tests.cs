using System;
using System.IO;
using System.Globalization;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Threading;

namespace ProBoo {
    class Tests {
        static string folder, output;
        static int checks;
        static void Verify(bool ok,string msg) {
            if (!ok) throw new Exception("FAILED: "+msg);
            checks++;
        }
        static IEnumerable<T> Children<T>(DependencyObject parent) where T:DependencyObject {
            if(parent is T) yield return (T)parent;
            for(int i=0;i<VisualTreeHelper.GetChildrenCount(parent);i++)
                foreach(var e in Children<T>(VisualTreeHelper.GetChild(parent,i)))yield return e;
        }
        static void Layout(Window w) {
            w.UpdateLayout();
            w.Dispatcher.Invoke(DispatcherPriority.ApplicationIdle,new Action(()=>{}));
            w.UpdateLayout();
        }
        static void Display(Window w) {
            w.WindowStartupLocation=WindowStartupLocation.Manual;
            w.Left=-14000;w.Top=-14000;w.ShowActivated=false;w.ShowInTaskbar=false;
            w.Show();Layout(w);
        }
        static Button ButtonWith(Window w,string label,int index=0) {
            Layout(w);
            var found=Children<Button>(w).Where(b=>AutomationProperties.GetName(b)==label && b.IsVisible).Skip(index).FirstOrDefault();
            Verify(found!=null,"missing control "+label+" in "+w.Title);
            return found;
        }
        static void Click(Window w,string label,int index=0) {
            var b=ButtonWith(w,label,index);Verify(b.IsEnabled,"disabled button "+label);
            b.RaiseEvent(new RoutedEventArgs(Button.ClickEvent));
            if(w.IsVisible)Layout(w);
        }
        static TextBox Field(Window w,string name) {Layout(w);return Children<TextBox>(w).First(b=>AutomationProperties.GetName(b)==name);}
        static bool Has(Window w,string message){Layout(w);return Children<TextBlock>(w).Any(t=>t.Text==message);}
        static void Capture(Window w,string name) {
            Layout(w);
            var bitmap=new RenderTargetBitmap((int)w.ActualWidth,(int)w.ActualHeight,96,96,PixelFormats.Pbgra32);
            bitmap.Render(w);
            var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(bitmap));
            using(var file=File.Create(Path.Combine(output,name+".png")))png.Save(file);
        }
        static void Domain() {
            var today=DateTime.Today;
            var db=new Store(folder);
            var note=new Entry{Kind=Kind.Notes,Title="Ideas 🎯",Body="ગુજરાતી\n100% & <plan> 你好\r\n"+new string('n',80000)};
            db.Change(d=>d.Save(note));
            db.Change(d=>Controller.SetPin(d,note.Kind,note.Id,true));
            var copy=new Store(folder);
            Verify(copy.Data.Get(note.Id).Body==note.Body,"long Unicode and line breaks");
            Verify(copy.Data.Pins.Count==1,"pin reload");
            Verify(copy.Data.Browse(Kind.Notes,"All","100% & <PLAN>",today).Count()==1,"body search");
            db.Change(d=>d.Purge(note.Id));Verify(db.Data.Get(note.Id)!=null,"live items protected");
            db.Change(d=>d.Trash(note.Id));Verify(db.Data.Pins.Count==0,"pin removed on Trash");
            db.Change(d=>d.Restore(note.Id));Verify(db.Data.Entries.Single().Body==note.Body,"restore");
            db.Change(d=>{d.Trash(note.Id);d.Purge(note.Id);});
            Verify(new Store(folder).Data.Entries.Count==0,"delete persists");
            var task=new Entry{Kind=Kind.Tasks,Title="Morning",Dated=true,HasTime=true,Remind=true,Minutes=3};
            var habit=new Entry{Kind=Kind.Habits,Title="Read",Date=today.AddDays(-19),HasTime=true,Remind=true,Minutes=600};
            db.Change(d=>{d.Save(task);d.Save(habit);});
            var early=Reminder.Pending(db.Data,today.AddMinutes(-2)).Single();
            Verify(early.Lead && early.Id==task.Id,"5 minute advance over midnight");
            db.Change(d=>d.Get(task.Id).Early=early.Stamp);
            Verify(!Reminder.Pending(db.Data,today).Any(),"no repeated early alerts");
            Verify(Reminder.Pending(db.Data,today.AddMinutes(3)).Single().Id==task.Id,"on-time task");
            db.Change(d=>d.Toggle(task.Id,today));
            Verify(!Reminder.Pending(db.Data,today.AddMinutes(4)).Any(),"complete suppresses due alert");
            Verify(Reminder.Pending(db.Data,today.AddHours(10)).Single().Id==habit.Id,"daily habit");
            db.Change(d=>{for(int i=0;i<14;i++)d.Toggle(habit.Id,today.AddDays(-i));});
            Verify(db.Data.Get(habit.Id).Streak(today)==14,"long streak");
            Verify(!Reminder.Pending(db.Data,today.AddHours(10)).Any(),"check-in cancels alert");
            db.Change(d=>d.Toggle(habit.Id,today));
            Verify(db.Data.Get(habit.Id).Streak(today)==13,"open day preserves streak");
            db.Change(d=>d.Toggle(habit.Id,today.AddDays(-3)));
            Verify(db.Data.Get(habit.Id).Streak(today)==2,"streak stops at missing day");
            db.Change(d=>d.Toggle(habit.Id,today.AddDays(1)));
            Verify(!db.Data.Get(habit.Id).Checked(today.AddDays(1)),"future check-in refused");
            var nextDue=new Entry{Kind=Kind.Tasks,Title="Second task",Dated=true,HasTime=true,Remind=true,Minutes=600};
            var sameTime=db.Data.Copy();sameTime.Save(nextDue);
            Verify(Reminder.Pending(sameTime,today.AddHours(10)).Count()==2,"two simultaneous alerts");
            sameTime.Trash(nextDue.Id);
            Verify(Reminder.Pending(sameTime,today.AddHours(10)).Single().Id==habit.Id,"cancel simultaneous alert");
            Verify(!Reminder.Pending(sameTime,today.AddHours(10).AddMinutes(16)).Any(),"no stale alert");
            var weekday=habit.Copy();weekday.Days=62;weekday.Date=new DateTime(2024,2,27);
            Verify(weekday.Scheduled(new DateTime(2024,2,29)) && !weekday.Scheduled(new DateTime(2024,3,2)),"weekday schedule");
            bool rejected=false;
            try{ db.Change(d=>d.Entries.Add(new Entry()));}catch(InvalidDataException){rejected=true;}
            Verify(rejected && db.Data.Entries.Count==2,"invalid transaction rolls back");
            File.WriteAllText(db.PathName,"corrupt fixture");
            var recovered=new Store(folder);Verify(recovered.Recovered && recovered.Data.Get(habit.Id)!=null,"backup recovery");
            Console.WriteLine("Storage, recovery, scheduling and streak tests passed.");
        }
        static void WidgetPreview(Controller host) {
            var scene=new DrawingVisual();
            using(var dc=scene.RenderOpen()) {
                var stops=new GradientStopCollection {
                    new GradientStop(Color.FromRgb(12,28,62),0),
                    new GradientStop(Color.FromRgb(23,84,104),0.45),
                    new GradientStop(Color.FromRgb(51,32,85),1)
                };
                dc.DrawRectangle(new LinearGradientBrush(stops,24),null,new Rect(0,0,1520,460));
                int i=0;
                foreach(Kind kind in Enum.GetValues(typeof(Kind))) {
                    var w=host.Windows[kind+"/"];w.Width=350;w.Height=380;Layout(w);
                    var snap=new RenderTargetBitmap(350,380,96,96,PixelFormats.Pbgra32);
                    snap.Render(w);
                    dc.DrawImage(snap,new Rect(30+370*i++,40,350,380));
                }
            }
            var picture=new RenderTargetBitmap(1520,460,96,96,PixelFormats.Pbgra32);
            picture.Render(scene);
            var png=new PngBitmapEncoder();png.Frames.Add(BitmapFrame.Create(picture));
            using(var file=File.Create(Path.Combine(output,"WidgetsPreview.png")))png.Save(file);
        }
        static void WidgetOperations(Controller host,Kind kind) {
            var main=host.Main;var db=host.Db;
            var widget=host.Windows[kind+"/"];
            string noun=kind==Kind.Notes?"note":kind==Kind.Tasks?"task":"habit";
            string title=kind==Kind.Notes?"Note title":kind==Kind.Tasks?"Task title":"Habit name";
            string body=kind==Kind.Notes?"Write your note…":"Description (optional)";
            string submit=kind==Kind.Notes?"Done":"Save";
            string name="Widget "+noun;
            Click(main,kind.ToString());
            main.Hide();
            Click(widget,"New "+noun);
            var editor=host.CurrentEditor;
            Verify(editor!=null && editor.IsVisible,"widget opens new "+noun);
            Field(editor,title).Text=name; Field(editor,body).Text="A saved description";
            Click(editor,"Stick on desktop");Click(editor,submit);
            var item=db.Data.Entries.Single(a=>a.Title==name);
            var key=kind+"/"+item.Id;
            var sticky=host.Windows[key];
            Verify(!main.IsVisible && Has(widget,name) && Has(sticky,name),"create from "+noun+" list without workspace");
            Click(sticky,"Edit "+noun);
            editor=host.CurrentEditor;
            Verify(Field(editor,body).Text=="A saved description","read "+noun+" from sticky");
            Field(editor,title).Text=name+" edited";Click(editor,submit);
            Verify(Has(widget,name+" edited") && Has(sticky,name+" edited"),"update from "+noun+" sticky");
            if(kind!=Kind.Notes) {
                Click(sticky,"Complete "+noun);Verify(db.Data.Get(item.Id).Complete(DateTime.Today),"complete "+noun);
                Click(sticky,"Undo completion");Verify(!db.Data.Get(item.Id).Complete(DateTime.Today),"undo "+noun);
            }
            host.OnDialog=dialog=>{
                Verify(Has(dialog,name+" edited"),"confirm exact "+noun+" name");
                Capture(dialog,"Trash"+kind);Click(dialog,"Cancel");
            };
            Click(sticky,"Move to Trash");Verify(!db.Data.Get(item.Id).Deleted,"cancel "+noun+" deletion");
            host.OnDialog=dialog=>Click(dialog,"Move to Trash");
            Click(sticky,"Move to Trash");
            Verify(!host.Windows.ContainsKey(key) && !Has(widget,name+" edited"),"remove from "+noun+" sticky");
            Verify(host.Notice!=null && host.Notice.Title=="Moved to Trash","widget undo banner "+noun);
            Click(host.Notice,"Undo");Layout(main);
            Verify(host.Windows.ContainsKey(key) && !db.Data.Get(item.Id).Deleted,"undo restores widget "+noun);
            Click(host.Windows[key],"Move to Trash");Click(host.Notice,"Dismiss");
            host.Open(kind);Click(main,"Trash");Click(main,"Restore");
            Verify(Has(widget,name+" edited"),"restore "+noun+" to list widget");
            int index=db.Data.Browse(kind,"All","",DateTime.Today).ToList().FindIndex(a=>a.Id==item.Id);
            Click(widget,"Move to Trash",index);
            Verify(Has(main,name+" edited"),"trashed "+noun+" appears in workspace");
            Click(host.Notice,"Dismiss");
            host.OnDialog=dialog=>Click(dialog,"Cancel");
            Click(main,"Delete permanently");
            Verify(db.Data.Get(item.Id).Deleted,"cancel permanent deletion "+noun);
            host.OnDialog=dialog=>{Capture(dialog,"Purge"+kind);Click(dialog,"Delete permanently");};
            Click(main,"Delete permanently");
            Verify(new Store(Path.Combine(folder,"ui")).Data.Get(item.Id)==null,"purge "+noun+" from disk");
        }
        static void ContentChecks() {
            var friday=new DateTime(2026,12,25,12,0,0);
            Verify(Library.Ideas.Count==185 && Library.Ideas.Select(a=>a.Id).SequenceEqual(Enumerable.Range(1,185)),"185 stable idea IDs");
            Verify(Library.Match("Workday","").Count()==18 && Library.Match("Top 15","").Count()==15 &&
                Library.Match("Questions","").Count()==20 && Library.Match("All 150","").Count()==150,"all library sections");
            Verify(Library.Ideas.Take(150).Select(a=>a.Topic).Distinct().Count()==15,"all topics");
            Verify(Library.Match("Questions","185").Single().Title.Contains("Journalling"),"search across sections");
            Verify(Library.Match("Workday","PROGRamming").Any(a=>a.Id==93),"case independent search");
            foreach(var kind in new[]{Kind.Tasks,Kind.Habits}) {
                Verify(Library.Ideas.All(a=>{
                    var entry=a.Draft(kind,false,friday);
                    return entry.Valid() && entry.Kind==kind && entry.Title==a.Title && entry.Body==a.Body &&
                        entry.Minutes==a.Minutes && entry.HasTime && entry.Remind &&
                        (kind==Kind.Habits?entry.Days==127:entry.Due>friday);
                }),"every idea prefills "+kind);
            }
            var ten=Library.Match("Workday","").First(a=>a.Minutes==600);
            Verify(ten.Draft(Kind.Tasks,true,friday).Due==friday.Date.AddDays(3).AddHours(10),"next weekday after Friday morning");
            Verify(ten.Draft(Kind.Habits,true,friday).Days==62,"workday habit uses weekdays");
            Verify(Library.Ideas.Last().Draft(Kind.Tasks,true,friday).Due==friday.Date.AddMinutes(1290),"evening journal tonight");
            Verify(Library.Readings.Count==111 && Library.Readings.Count(a=>a.Type=="Q")==28 &&
                Library.Readings.Count(a=>a.Type=="R")==58 && Library.Readings.Count(a=>a.Type=="P")==25,"reading types");
            var morning=friday.Date.AddHours(8);var evening=friday.Date.AddHours(20);
            Verify(Library.Current(morning.AddSeconds(-1))!=Library.Current(morning),"8 AM boundary");
            Verify(Library.Current(evening.AddSeconds(-1))==Library.Current(morning) &&
                Library.Current(evening)!=Library.Current(morning),"8 PM boundary");
            Verify(Library.Current(evening)==Library.Current(morning.AddDays(1).AddMinutes(-1)),"reading stable overnight");
            Verify(Enumerable.Range(0,111).Select(i=>Library.Current(morning.AddHours(i*12)).Body).Distinct().Count()==111,"full reading cycle");
            Verify(Library.Current(morning.AddHours(111*12))==Library.Current(morning),"restarts after full cycle");
            Verify(Library.Readings.All(a=>a.Note(morning).Valid() && a.Credit.Contains(a.Author) &&
                (a.Type!="R" || a.Credit.StartsWith("Reflection on"))),"save each reading with credit");
            var data=new Collection();
            Verify(!Library.AlertDue(data,morning.AddSeconds(-1)) && Library.AlertDue(data,morning),"daily alert only at window");
            Verify(!Library.AlertDue(data,morning.AddMinutes(15)),"skip stale morning reminder");
            data.LastReading=Library.Slot(morning);
            Verify(!Library.AlertDue(data,morning.AddMinutes(1)) && Library.AlertDue(data,evening),"no duplicates, evening enabled");
            data.DailyAlerts=false;Verify(!Library.AlertDue(data.Copy(),evening),"opt-out survives updates");
            string prior=Path.Combine(folder,"prior");
            Directory.CreateDirectory(prior);
            File.WriteAllText(Path.Combine(prior,"workspace.xml"),"<Collection><Format>1</Format><Entries><Entry><Id>sample</Id><Kind>Notes</Kind><Title>Earlier note</Title></Entry></Entries><Pins /></Collection>");
            var old=new Store(prior);
            Verify(old.Data.DailyAlerts && old.Data.Get("sample").Name=="Earlier note","read Windows 6.0 workspace");
            old.Change(d=>d.LastReading=Library.Slot(morning));
            Verify(!Library.AlertDue(new Store(prior).Data,morning),"relaunch suppresses duplicate");
            Console.WriteLine("Library, reading rotation, notification schedule and upgrade tests passed.");
        }
        static void LibraryControls() {
            string source=Path.Combine(folder,"library");
            var db=new Store(source);
            using(var host=new Controller(db,true)) {
                var main=host.Main;Display(main);
                var reading=Library.Current(DateTime.Now);
                Verify(Has(main,reading.Display),"current reading on workspace");
                Click(main,"Pin daily motivation");
                var widget=host.Windows["Motivation/"];
                Verify(Has(widget,reading.Display) && Has(widget,reading.Credit),"widget agrees with workspace");
                Click(widget,"Save reading as note");
                var note=host.CurrentEditor;
                Verify(Field(note,"Write your note…").Text.Contains(reading.Credit),"reading credit in note");
                Click(note,"Done");Verify(db.Data.Entries.Single().Body.Contains(reading.Display),"reading saved");
                Click(main,"Remove motivation widget");Verify(host.Windows.Count==0,"unpin motivation");
                Click(main,"Routine library");
                var shelf=main.Shelf;
                Capture(shelf,"Library");
                Click(shelf,"Next");Verify(Has(shelf,"Page 2 of 2"),"workday pagination");
                Click(shelf,"Previous");Click(shelf,"All 150");Verify(Has(shelf,"Page 1 of 15"),"all topics");
                Click(shelf,"Questions");Click(shelf,"Top 15");Click(shelf,"Workday");
                var ten=Library.Match("Workday","").First(a=>a.Minutes==600);
                Click(shelf,"Add "+ten.Title);
                var edit=host.CurrentEditor;
                Verify(Field(edit,"Habit name").Text==ten.Title && Field(edit,"Description (optional)").Text==ten.Body,"workday prefill");
                Click(edit,"Cancel");Verify(db.Data.Entries.Count==1,"cancel does not create habit");
                Click(shelf,"Add "+ten.Title);edit=host.CurrentEditor;
                Click(edit,"Stick on desktop");Click(edit,"Save");
                Verify(db.Data.Entries.Single(e=>e.Kind==Kind.Habits).Days==62 && host.Windows.Count==1,"save and pin library habit");
                Click(shelf,"Tasks");
                Field(shelf,"Search all 185 ideas").Text="185";
                var journal=Library.Ideas.Last();
                Click(shelf,"Add "+journal.Title);edit=host.CurrentEditor;
                Verify(Field(edit,"Task title").Text==journal.Title && Field(edit,"9:00").Text=="9:30","evening task prefill: "+Field(edit,"Task title").Text+" / "+Field(edit,"9:00").Text);
                Field(edit,"Task title").Text="My evening journal";
                Field(edit,"9:00").Text="8:40";Click(edit,"Remind me");Click(edit,"Save");
                var saved=db.Data.Entries.Single(e=>e.Kind==Kind.Tasks);
                Verify(saved.Title=="My evening journal" && !saved.Remind && saved.Minutes==1240,"customized task title, time and alert");
                Field(shelf,"Search all 185 ideas").Text="zzznosuchthing";
                Verify(Has(shelf,"No matching ideas. Try another keyword or clear your search."),"no results");
                Click(shelf,"Clear search");Click(shelf,"Close library");
                Click(main,"Tasks");Verify(Has(main,saved.Title),"created task on main screen");
                main.Hide();
                Click(host.Windows.Values.Single(),"Routine library");
                var opened=main.Shelf;
                Verify(!main.IsVisible && Has(opened,"Work from home   ·   10 AM – 5 PM   ·   Weekday habits during work hours"),"widget library opens for correct type");
                Click(opened,"Close library");
                host.Open(Kind.Tasks);
                var pref=new Preferences(host,main);Display(pref);Click(pref,"Daily motivation notifications");
                Verify(!new Store(source).Data.DailyAlerts,"notification preference persists");
                Click(pref,"Daily motivation notifications");Verify(new Store(source).Data.DailyAlerts,"alerts re-enabled");pref.Close();
                host.PrepareExit();foreach(var win in host.Windows.Values)win.Dismiss();main.Close();
            }
        }
        static void Windows() {
            var db=new Store(Path.Combine(folder,"ui"));
            using(var host=new Controller(db,true)) {
                var main=host.Main;
                Display(main); Capture(main,"Empty");
                var e=new Entry{Kind=Kind.Notes};
                var editor=new Editor(host,e,false);
                Display(editor);
                Field(editor,"Note title").Text="Internship ideas";
                Field(editor,"Write your note…").Text="Prepare for tomorrow’s check-in.\n\nAsk about the next milestone.";
                Click(editor,"Star note");Click(editor,"Stick on desktop");Capture(editor,"Editor");
                Verify(editor.FlushNote(),"autosave succeeds");
                Click(editor,"Done");
                Verify(db.Data.Get(e.Id).Star && host.Windows.Count==1,"autosave and sticky");
                var sticky=host.Windows.Values.Single();
                Verify(Has(sticky,"★  "+e.Title),"sticky reflects saved note");
                Click(sticky,"Toggle contrast for bright wallpaper");Capture(sticky,"Sticky");
                Click(sticky,"Remove widget and keep items");
                Verify(host.Windows.Count==0 && !db.Data.Get(e.Id).Deleted,"unpin preserves data");
                db.Change(d=>{
                    d.Save(new Entry{Kind=Kind.Notes,Title="Weekly review",Body="What did I finish? What should I practice next?",Dated=true});
                    d.Save(new Entry{Kind=Kind.Notes,Title="Books to read",Body="Meditations\nDiscourses\nAtomic Habits"});
                    d.Save(new Entry{Kind=Kind.Notes,Title="Desk setup",Body="Move the notebook closer and put the phone away."});
                    d.Save(new Entry{Kind=Kind.Tasks,Title="Review the presentation",Priority=2,Date=DateTime.Today.AddDays(1),Dated=true,HasTime=true,Remind=true});
                    d.Save(new Entry{Kind=Kind.Tasks,Title="Organize files"});
                    d.Save(new Entry{Kind=Kind.Habits,Title="Read for 20 minutes",Body="Before work",Date=DateTime.Today.AddDays(-6),HasTime=true});
                });
                Click(main,"Notes");Capture(main,"Notes");Click(main,"Add Notes widget");
                Field(main,"Search notes").Text="milestone";Verify(!Has(main,"Weekly review"),"search removes other results");
                Click(main,"Clear search");
                Click(main,"Tasks");Capture(main,"Tasks");
                Click(main,"Add Tasks widget");
                var tasks=host.Windows["Tasks/"];Click(tasks,"Complete task");
                Verify(db.Data.Entries.Count(t=>t.Done)==1 && !Has(main,"Review the presentation"),"task widget sync");
                Click(tasks,"Undo completion");Verify(Has(main,"Review the presentation"),"task undo");
                var task=new Entry {Kind=Kind.Tasks, Dated=true};
                var add=new Editor(host,task,false); Display(add); Click(add,"Save");Verify(add.IsVisible,"blank task blocked");
                Field(add,"Task title").Text="Write project update";Click(add,"High");Click(add,"Tomorrow");Click(add,"Remind me");
                Field(add,"9:00").Text="13:00";Click(add,"Save");Verify(add.IsVisible,"invalid hour blocked");
                Field(add,"9:00").Text="12:15";Click(add,"AM");Capture(add,"TaskEditor");Click(add,"Save");
                Verify(db.Data.Get(task.Id).Minutes==735 && Has(tasks,"Write project update"),"12PM and live widget update");
                Click(main,"Habits");Click(main,"Add Habits widget");
                var habits=host.Windows["Habits/"];
                Click(habits,"Complete habit");Verify(Has(main,"1 day streak"),"habit streak refresh");
                Click(habits,"Undo completion");Verify(Has(main,"0 day streak"),"undo check-in");
                var habit=db.Data.Entries.Single(a=>a.Kind==Kind.Habits);
                db.Change(d=>{for(int day=0;day<5;day++)d.Toggle(habit.Id,DateTime.Today.AddDays(-day));});
                Click(main,"Habits");Capture(main,"Habits");
                var editHabit=new Editor(host,habit.Copy(),false);Display(editHabit);Capture(editHabit,"HabitEditor");
                Field(editHabit,"Habit name").Text="Read one chapter";Click(editHabit,"Save");
                Verify(Has(habits,"Read one chapter") && Has(main,"5 day streak"),"rename preserves check-ins");
                db.Change(d=>d.Trash(habit.Id));Click(main,"Trash");Click(main,"Restore");
                Verify(Has(habits,"Read one chapter"),"restore refreshes widget");
                Click(main,"Add Motivation widget");
                WidgetPreview(host);
                Click(main,"Remove Motivation widget");
                foreach(Kind kind in new[]{Kind.Notes,Kind.Tasks,Kind.Habits}) WidgetOperations(host,kind);
                main.Width=950;main.Height=590;Layout(main);Capture(main,"Compact");
                Verify(Children<ScrollViewer>(main).All(element=>element.ScrollableHeight<1),"empty state fits small window");
                var pref=new Preferences(host,main);Display(pref);Capture(pref,"Settings");pref.Close();
                foreach(var s in host.Windows.Values){s.Width=300;s.Height=220;Layout(s);Capture(s,"Widget"+s.Title.Split(' ').Last());}
                Click(main,"Tasks");Field(main,"Search tasks").Text="update";
                Verify(!Has(main,"Organize files") && Has(main,"Write project update"),"task search after navigation");
                Click(main,"Clear search");
                Click(main,"Stick on desktop");
                Verify(host.Windows.Count==4,"card pin creates a sticky");
                Click(main,"Remove desktop sticky");
                Verify(host.Windows.Count==3,"unpin through workspace");
                var reopened=new Store(Path.Combine(folder,"ui"));
                Verify(reopened.Data.Pins.Count==3 && reopened.Data.Get(habit.Id).Streak(DateTime.Today)==5,"restart pins and history");
                host.PrepareExit(); foreach(var s in host.Windows.Values)s.Dismiss();main.Close();
                using(var second=new Controller(reopened,true)) {
                    second.Start(true);
                    Verify(!second.Main.IsVisible && second.Windows.Count==3,"tray start restores all widgets with workspace hidden");
                    Verify(Has(second.Windows["Habits/"],"Read one chapter"),"restored widget displays the edited habit");
                    var taskWidget=second.Windows["Tasks/"];
                    Click(taskWidget,"Complete task");
                    second.Open(Kind.Tasks);
                    Verify(Has(second.Main,"2 open   ·   1 completed"),"cold start check-in visible when main window opens");
                    second.PrepareExit();foreach(var win in second.Windows.Values)win.Dismiss();second.Main.Close();
                }
                Console.WriteLine("WPF controls, editor, live widget and restart tests passed.");
            }
        }
        static void Surfaces() {
            string path=Path.Combine(folder,"startup");
            var db=new Store(path);
            var now=DateTime.Today.AddHours(11);
            var task=new Entry {Kind=Kind.Tasks,Title="Prepare for the design review",Dated=true,HasTime=true,Minutes=665,Remind=true};
            var habit=new Entry {Kind=Kind.Habits,Title="Read a chapter",Dated=true,HasTime=true,Minutes=665,Remind=true};
            var note=new Entry {Kind=Kind.Notes,Title="Trip ideas",Body="First saved version"};
            db.Change(d=>{
                d.Save(note);d.Save(task);d.Save(habit);
                foreach(Kind kind in Enum.GetValues(typeof(Kind)))Controller.SetPin(d,kind,"",true);
            });
            db=new Store(path);
            using(var host=new Controller(db,true)) {
                var main=host.Main;
                main.WindowStartupLocation=WindowStartupLocation.Manual;
                main.Left=-14500;main.Top=-14500;main.ShowInTaskbar=false;main.ShowActivated=false;
                host.Start(true);
                Verify(!main.IsVisible && host.Windows.Count==4 && host.Windows.Values.All(w=>w.IsVisible),"all four widgets without opening workspace");
                host.Pulse(now);
                Verify(host.Notice!=null && host.Notice.Title=="Task in 5 minutes" && !host.Notice.ShowActivated,"non-activating advance alert at sign-in");
                Capture(host.Notice,"Reminder");Click(host.Notice,"Dismiss");host.Pulse(now.AddSeconds(12));
                Verify(host.Notice==null,"no duplicate advance notification");
                host.Pulse(now.AddMinutes(5));host.Pulse(now.AddMinutes(5).AddSeconds(12));
                Verify(host.Notice.Title=="Task due","task notification when due");
                Click(host.Notice,"Mark done");Layout(main);
                Verify(db.Data.Get(task.Id).Done && host.Notice.Title=="Time for your habit","queue habit notification after task");
                Click(host.Notice,"Mark done");Layout(main);
                Verify(db.Data.Get(habit.Id).Checked(now) && !main.IsVisible,"habit checked from alert without main");
                host.Pulse(now.Date.AddHours(20));Capture(host.Notice,"Reading");
                var motivation=Library.Current(now.Date.AddHours(20));
                Verify(Has(host.Notice,motivation.Display+"\n"+motivation.Credit),"evening motivation reminder");
                Click(host.Notice,"Dismiss");host.Pulse(now.Date.AddHours(20).AddMinutes(1));
                Verify(host.Notice==null,"no duplicate motivation");
                var moved=new Entry{Kind=Kind.Tasks,Title="Reschedule this",Minutes=900,Dated=true,HasTime=true,Remind=true};
                db.Change(d=>d.Save(moved));host.Pulse(DateTime.Today.AddMinutes(900));
                Verify(host.Notice!=null,"task due before rescheduling");
                moved.Minutes+=60;db.Change(d=>d.Save(moved));
                Verify(host.Notice==null,"remove stale reminder when due time changes");
                host.ShowMenu();Capture(host.Menu,"QuickMenu");Click(host.Menu,"Open ProBoo");Layout(main);
                Verify(main.IsVisible && host.Menu==null,"tray menu opens workspace");
                Click(main,"Settings");Verify(main.SettingsPanel.IsVisible,"settings opens");
                Click(main.SettingsPanel,"Close");Verify(main.SettingsPanel==null,"settings closes");
                Click(main,"Edit note");var edit=host.CurrentEditor;
                Verify(Field(edit,"Write your note…").ContextMenu.Items.Count==6,"themed text menu");
                Field(edit,"Note title").Clear();Field(edit,"Write your note…").Clear();
                host.OnDialog=q=>{Capture(q,"NoteWarning");Click(q,"Keep editing");};
                Click(edit,"Close and save");Layout(main);
                Verify(edit.IsVisible && db.Data.Get(note.Id).Body=="First saved version","empty note retry preserves saved text");
                host.OnDialog=q=>Click(q,"Discard changes");
                Click(edit,"Close and save");Layout(main);
                Verify(host.CurrentEditor==null && db.Data.Get(note.Id).Title=="Trip ideas","discard empty note retains saved version");
                Click(main,"Stick on desktop");var pin=db.Data.Find(Kind.Notes,note.Id);
                host.OnDialog=q=>Click(q,"Move to Trash");
                Click(main,"Move to Trash");Verify(db.Data.Get(note.Id).Deleted,"move from main");
                Click(main,"Undo");var restored=db.Data.Find(Kind.Notes,note.Id);
                Verify(restored!=null && pin.X==restored.X && pin.Y==restored.Y,"undo keeps desktop placement");
                foreach(var kind in new[]{"Tasks","Habits"}) {
                    Click(main,kind);string noun=kind=="Tasks"?"task":"habit";
                    Click(main,"New "+noun);edit=host.CurrentEditor;
                    var name=Field(edit,kind=="Tasks"?"Task title":"Habit name");name.Text="Pending change";
                    host.OnDialog=q=>{Capture(q,"Unsaved");Click(q,"Keep editing");};
                    Click(edit,"Cancel");Layout(main);
                    Verify(edit.IsVisible && name.Text=="Pending change","keep editing "+noun);
                    host.OnDialog=q=>Click(q,"Discard changes");
                    Click(edit,"Cancel");Layout(main);
                    Verify(host.CurrentEditor==null && !db.Data.Entries.Any(x=>x.Title=="Pending change"),"discard unsaved "+noun);
                }
                host.PrepareExit();foreach(var w in host.Windows.Values)w.Dismiss();main.Close();
            }
            var saved=new Store(path);
            Verify(saved.Data.Get(task.Id).Done && saved.Data.Get(habit.Id).Checked(now),"alert actions persist after restart");
            Console.WriteLine("Glass prompts, sign-in, live alert actions, undo and tray tests passed.");
        }
        static void Coding() {
            string path=Path.Combine(folder,"dev");
            var db=new Store(path);
            var task=new Entry{Title="Test the feature pipeline",Project="Churn prediction",Kind=Kind.Tasks,Dated=true,Priority=2};
            var now=DateTime.UtcNow;
            db.Change(d=>{
                d.Save(task);
                d.Save(new Entry{Kind=Kind.Tasks,Project="Internship",Title="Write the weekly update",Dated=true});
                d.Save(new Entry{Kind=Kind.Tasks,Project="API",Title="Add a regression test",Started=true});
                d.Save(new Entry{Kind=Kind.Tasks,Project="Churn prediction",Title="Split the dataset",Done=true});
                foreach(Kind kind in Enum.GetValues(typeof(Kind)))Controller.SetPin(d,kind,"",true);
            });
            using(var host=new Controller(db,true)) {
                var main=host.Main;Display(main);
                host.Refresh();
                var stable=host.Windows["Tasks/"];
                var card=Children<TextBlock>(stable).First(t=>t.Text==task.Title);
                for(int i=0;i<4;i++){
                    Click(main,"New note");
                    var note=host.CurrentEditor;
                    Verify(!note.Topmost && note.Owner==null && main.IsEnabled,"modeless note editor");
                    Field(note,"Note title").Text="Daily review "+i;
                    Field(note,"Write your note…").Text="Progress log";
                    Verify(note.FlushNote(),"save while open");
                    Click(note,"Minimize note");
                    Verify(note.WindowState==WindowState.Minimized && !note.Topmost,"note stays minimized");
                    host.Open(null);
                    Verify(note.WindowState==WindowState.Minimized,"workspace does not reopen a minimized note");
                    note.WindowState=WindowState.Normal;Layout(note);
                    Click(note,"Close and save");Layout(main);
                    Verify(host.CurrentEditor==null && !note.IsVisible,"closed note releases editor");
                    Click(main,"Edit note");note=host.CurrentEditor;
                    Field(note,"Write your note…").Text="Final revision "+i;
                    Click(note,"Close and save");Layout(main);
                    Verify(db.Data.Entries.Any(e=>e.Body=="Final revision "+i),"close flushes edits");
                    Verify(!Application.Current.Windows.OfType<Editor>().Any(),"no hidden editor after close");
                }
                Verify(Children<TextBlock>(stable).Any(t=>t==card),"note activity never rebuilds task widget");
                Verify(host.Windows.Count==4 && host.Windows.Values.All(w=>!w.Topmost && !w.ShowActivated),"four passive desktop widgets");
                Click(main,"Projects & study");var desk=host.Desk;
                Verify(desk!=null && Has(desk,task.Title),"board lists existing tasks");
                Capture(desk,"Board");
                var query=Field(desk,"Search projects and tasks");
                query.Text="churn";
                Verify(!Has(desk,"Add a regression test") && Has(desk,task.Title),"filter by project");
                Click(desk,"Move to In progress");
                Verify(db.Data.Get(task.Id).Started,"move card between columns");
                Click(desk,"Move to Done");Verify(db.Data.Get(task.Id).Done,"finish task on board");
                Click(desk,"Move to In progress",db.Data.Browse(Kind.Tasks,"All","",DateTime.Today)
                    .Where(t=>t.Project==task.Project && t.Done).ToList().FindIndex(t=>t.Id==task.Id));
                Verify(!db.Data.Get(task.Id).Done,"reopen task");
                Click(desk,"25 min");Click(desk,"Focus");
                Verify(db.Data.Focus.Minutes==25 && db.Data.Focus.TaskId==task.Id,"task-linked focus");
                Click(desk,"Pause");
                var paused=new Store(path).Data.Focus;
                Verify(paused.PausedSeconds>0 && paused.Remaining(now.AddHours(6))==paused.PausedSeconds,"paused timer survives restart");
                Click(desk,"Resume");
                Verify(db.Data.Focus.PausedSeconds==0,"focus resumes");
                var end=db.Data.Focus.UntilUtc;
                host.UpdateClock(end.AddSeconds(1));Layout(desk);
                Verify(db.Data.Focus==null && db.Data.MinutesOn(end.ToLocalTime())==25,"one session counted");
                host.UpdateClock(end.AddMinutes(1));Verify(db.Data.MinutesOn(end.ToLocalTime())==25,"focus total is idempotent");
                Click(host.Notice,"Take 5 min");
                Verify(db.Data.Focus.Break && db.Data.Focus.Minutes==5,"break after focus");
                host.UpdateClock(db.Data.Focus.UntilUtc.AddSeconds(1));Layout(desk);
                Verify(host.Notice.Title=="Break complete" && db.Data.MinutesOn(end.ToLocalTime())==25,"break excluded from work minutes");
                Click(host.Notice,"Dismiss");Click(desk,"Start focus");
                host.OnDialog=q=>Click(q,"Keep going");Click(desk,"Stop");Verify(db.Data.Focus!=null,"cancel stop");
                host.OnDialog=q=>Click(q,"Stop session");Click(desk,"Stop");Verify(db.Data.Focus==null,"stop early");
                Click(desk,"Study cards");Click(desk,"Add 12 practice cards");
                Verify(db.Data.Records.Count==12 && StudyRecord.AddSamples(db.Data.Copy())==0,"starter cards import once");
                var hard=db.Data.Records.First().Copy();hard.Grade(1,now);
                Verify(hard.NextUtc==now.AddHours(6),"hard review interval");
                Click(desk,"Show answer");Capture(desk,"Study");
                Click(desk,"Again  ·  10 min");
                Verify(db.Data.Records.Count(x=>x.NextUtc>DateTime.UtcNow)==1,"review scheduled");
                Click(desk,"New card");var form=desk.Form;
                Click(form,"Save");Verify(form.IsVisible,"incomplete study card refused");
                Field(form,"Question").Text="What is a generator?";
                Field(form,"Answer").Text="It yields values lazily.";
                Field(form,"Topic (optional)").Text="Internship";
                Click(form,"Save");
                var filter=Field(desk,"Search cards and topics");filter.Text="Internship";
                Click(desk,"Show answer");Click(desk,"Got it  ·  1 day");
                Verify(db.Data.Records.Single(r=>r.Topic=="Internship").Level==1,"successful card advances");
                Click(desk,"Edit study card");form=desk.Form;
                Field(form,"Answer").Text="A generator yields a sequence on demand.";Click(form,"Save");
                Verify(db.Data.Records.Single(r=>r.Topic=="Internship").Level==0,"changed answer is due again");
                host.OnDialog=q=>Click(q,"Move to Trash");Click(desk,"Move to Trash");Click(desk,"Trash");Click(desk,"Restore");
                Verify(!db.Data.Records.Any(r=>r.Deleted),"restore from study trash");
                Click(desk,"ML experiments");Click(desk,"Log experiment");form=desk.Form;
                Field(form,"Model or run name").Text="Baseline";
                Field(form,"Dataset and validation split").Text="Churn v2 · holdout A";
                Field(form,"Metric").Text="F1";
                Field(form,"Score").Text="NaN";Click(form,"Save");Verify(form.IsVisible,"reject non-finite metrics");
                Field(form,"Score").Text="0.68";Click(form,"Save");
                Click(desk,"Copy as new run");form=desk.Form;
                Verify(Field(form,"Score").Text=="","new run requires fresh score");
                Field(form,"Model or run name").Text="Gradient boosting";
                Field(form,"Score").Text="0.81";
                Field(form,"Parameters, observations and next step").Text="Depth 4, 200 trees. Check recall on rare segments.";
                Click(form,"Save");Capture(desk,"Experiments");
                var saved=new Store(path).Data;
                var best=saved.Records.Single(r=>r.Title=="Gradient boosting");
                Verify(best.Best(saved.Records),"higher-is-better comparison");
                var different=best.Copy();different.Topic="other split";different.Score=1;
                Verify(!best.Comparable(different),"different validation set excluded");
                different.Topic=best.Topic;different.Lower=true;
                Verify(!best.Comparable(different),"opposite metric direction excluded");
                different.Lower=false;different.Metric="AUC";Verify(!best.Comparable(different),"unlike metrics excluded");
                var loss=best.Copy();loss.Lower=true;loss.Score=.6;loss.Metric="Loss";
                var other=loss.Copy();other.Score=.8;
                Verify(loss.Best(new[]{loss,other}) && !other.Best(new[]{loss,other}),"lower is better");
                desk.Close();host.CloseMain();
                Verify(!main.IsVisible && host.Windows.Values.All(w=>w.IsVisible),"widgets stay after closing workspace");
                host.PrepareExit();foreach(var w in host.Windows.Values)w.Dismiss();main.Close();
            }
            Console.WriteLine("Editor lifetimes, project board, study cards, timers and experiment comparisons passed.");
        }
        static void Education() {
            string path=Path.Combine(folder,"learn");
            var db=new Store(path);
            var embedded=new Courses(null);
            Verify(embedded.Python.Count==18 && embedded.ML.Count==51,"standard course counts");
            foreach(var e in embedded.ML.Concat(embedded.Python))
                Verify(e.Body.Length>100 && e.Code.Length>0 && e.Answer.Length>0 && e.Output.Length>0 &&
                    e.Question.Contains("?") && e.Tip.Length>0 && e.Exercise.Length>0,"complete lesson "+e.Title);
            Directory.CreateDirectory(path);
            var corrupt=Path.Combine(path,"bad.proboo");File.WriteAllText(corrupt,"broken");
            Verify(new Courses(corrupt).Warning!=null,"damaged pack fallback");
            using(var host=new Controller(db,true)){
                var main=host.Main;Display(main);host.Refresh();
                main.Width=950;main.Height=590;Capture(main,"LearningEntry");
                Click(main,"Learn");var reader=host.Reader;
                Verify(reader!=null && (reader.Current.Id.StartsWith("py-") || reader.Current.Id=="lab-1.1"),"Python landing");
                if(!String.IsNullOrEmpty(Environment.GetEnvironmentVariable("PROBOO_TEST_COURSE"))) {
                    Verify(reader.Book.Python.Count==371,"all private lessons available");
                    foreach(var topic in reader.Book.Python)Verify(topic.Source.HasElements && topic.First<=topic.Last
                        && topic.Answer.Length>0 && topic.Question.Length<=240 && topic.Lab!=null,"private mapping "+topic.Number);
                    Click(reader,"Page 11");Verify(Has(reader,"Python   /   Original page 11 of 365"),"page viewer");
                    Click(reader,"Next page");Click(reader,"Previous page");Click(reader,"Back to lesson");
                    var find=Field(reader,"Find a topic or number");
                    find.Text="3.5 Variables";Click(reader,"Variables");
                    Verify(reader.Current.Number=="3.5" && Children<System.Windows.Controls.Image>(reader).Count()>1,"inline figures");
                    Capture(reader,"PrivateCheck");
                    find.Text="9.2.8";Click(reader,"Tuple operations");
                    Verify(Has(reader,"Operation   ·   Code   ·   Meaning"),"table columns preserved");
                    find.Text="18.4.9";Click(reader,"Async vs Threading vs Multiprocessing");
                    Verify(reader.Current.Last==365 && !ButtonWith(reader,"Next lesson").IsEnabled,"final Python lesson");
                    Click(reader,"Chapter lab");Verify(Has(reader,"Coordinate asynchronous work"),"supplementary practice");
                }
                Click(reader,"Machine learning");
                Verify(Has(reader,embedded.ML[0].Title) && !ButtonWith(reader,"Previous").IsEnabled,"ML landing");
                Click(reader,"Next lesson");Click(reader,"Previous");
                var query=Field(reader,"Find a topic or number");query.Text="gradients and opt";
                Click(reader,"Gradients and optimization");Click(reader,"Clear search");
                Capture(reader,"Learning");
                Click(reader,"Bookmark");Click(reader,"Saved lessons");
                Verify(db.Data.SavedLessons.Single()==reader.Current.Id,"save lesson");
                Click(reader,"Saved lessons");Click(reader,"Mark complete");
                Click(reader,"Show answer");Verify(Has(reader,reader.Current.Answer),"answer revealed");
                Click(reader,"Hide answer");Click(reader,"Save study card");
                Verify(db.Data.Records.Single().Details==reader.Current.Answer,"lesson to study card");
                Click(reader,"Create practice task");
                Verify(Field(host.CurrentEditor,"Task title").Text.Contains(reader.Current.Title),"task template");
                Click(host.CurrentEditor,"Save");
                Verify(db.Data.Entries.Single().Body==reader.Current.Exercise,"save exercise");
                Click(reader,"Reading list");ButtonWith(reader,"Dive into Deep Learning · PyTorch");Click(reader,"Back to lesson");
                string id=reader.Current.Id;
                Click(reader,"Close");Click(main,"Learn");reader=host.Reader;
                Verify(reader.Current.Id==id && !ButtonWith(reader,"Save study card").IsEnabled,"resume without duplicate");
                var saved=new Store(path).Data;
                Verify(saved.LessonsDone.Single()==id && saved.SavedLessons.Single()==id && saved.LastML==id,"persist course state");
                Click(reader,"Remove bookmark");Click(reader,"Completed");
                Verify(!db.Data.LessonsDone.Any() && !db.Data.SavedLessons.Any(),"undo lesson state");
                reader.Width=900;reader.Height=550;
                query=Field(reader,"Find a topic or number");query.Text="capstone II";
                Click(reader,"Capstone II · Ship a classifier");Capture(reader,"SmallLearning");
                Verify(!ButtonWith(reader,"Next lesson").IsEnabled,"final ML lesson");
                Click(reader,"Close");host.PrepareExit();main.Close();
            }
            Console.WriteLine("Course, study cards, navigation and task integration passed.");
        }
        static void DailyReminders() {
            var today=DateTime.Today;
            var path=Path.Combine(folder,"notifications");
            var db=new Store(path);
            var reminder=new Entry{Title="Stretch",Kind=Kind.Tasks,Daily=true,Dated=true,HasTime=true,Remind=true,ReminderOnly=true,Minutes=610};
            db.Change(d=>d.Save(reminder));
            Verify(!Reminder.Pending(db.Data,today.AddMinutes(605)).Any(),"standalone alerts skip five minute lead");
            var first=Reminder.Pending(db.Data,today.AddMinutes(610)).Single();
            Verify(!first.Lead && first.Due==today.AddMinutes(610),"exact reminder time");
            db.Change(d=>d.Get(reminder.Id).Alert=first.Stamp);
            Verify(!Reminder.Pending(db.Data,today.AddMinutes(611)).Any(),"no duplicate reminder");
            db.Change(d=>d.Toggle(reminder.Id,today));
            var data=new Store(path).Data;
            Verify(data.Get(reminder.Id).Complete(today) && !data.Get(reminder.Id).Complete(today.AddDays(1)),"daily reset on restart");
            Verify(!data.Browse(Kind.Tasks,"Open","",today).Any() && data.Browse(Kind.Tasks,"Open","",today.AddDays(1)).Count()==1,"daily returns to open");
            Verify(data.Browse(Kind.Tasks,"Today","",today.AddDays(3)).Count()==1,"daily appears in future Today list");
            Verify(Reminder.Pending(data,today.AddDays(1).AddMinutes(610)).Single().Stamp!=first.Stamp,"tomorrow due again");
            var midnight=new Entry{Title="Late task",Kind=Kind.Tasks,Date=today.AddDays(-1),Dated=true,Daily=true,Minutes=3,HasTime=true,Remind=true};
            db.Change(d=>{d.Save(midnight);d.Toggle(midnight.Id,today);});
            var early=Reminder.Pending(db.Data,today.AddDays(1).AddMinutes(-2)).Single();
            Verify(early.Lead && early.Due==today.AddDays(1).AddMinutes(3),"tomorrow’s advance reminder crosses midnight even after check-in");
            Verify(Reminder.Pending(db.Data,today.AddDays(1).AddMinutes(3)).Single().Id==midnight.Id,"tomorrow’s daily task fires");
            using(var host=new Controller(db,true)) {
                var main=host.Main;Display(main);
                Click(main,"New reminder");var edit=host.CurrentEditor;
                Field(edit,"Reminder title").Text="Prepare tomorrow’s work";Click(edit,"Tomorrow");
                Field(edit,"9:00").Text="8:30";Click(edit,"Daily");
                Capture(edit,"NewReminder");Click(edit,"Save");
                var entry=db.Data.Entries.Single(e=>e.Title.Contains("tomorrow"));
                Verify(entry.Daily && entry.ReminderOnly && entry.Remind && entry.Date==today.AddDays(1),"new daily reminder persisted");
                Click(main,"Tasks");Field(main,"Search tasks").Text="Prepare";
                Click(main,"Edit task");edit=host.CurrentEditor;Click(edit,"Once");Click(edit,"Save");
                var single=new Store(path).Data.Get(entry.Id);
                Verify(!single.Daily && single.ReminderOnly,"change to once");
                Verify(!Reminder.Pending(db.Data,single.Date.AddDays(1).AddMinutes(single.Minutes)).Any(n=>n.Id==single.Id),"one-time does not repeat");
                Click(main,"New task");edit=host.CurrentEditor;
                Field(edit,"Task title").Text="Build a baseline";Click(edit,"Daily");Click(edit,"Save");
                Verify(db.Data.Entries.Any(e=>e.Title=="Build a baseline" && e.Remind && e.Daily && e.HasTime),"daily task toggle");
                Click(main,"Notes");Click(main,"New note");edit=host.CurrentEditor;
                Field(edit,"Note title").Text="Journal before bed";Click(edit,"Make a reminder from this note");
                Verify(Field(host.CurrentEditor,"Reminder title").Text=="Journal before bed","note to reminder");
                Click(host.CurrentEditor,"Cancel");
                host.PrepareExit();main.Close();
            }
            Console.WriteLine("One-time, daily, note-derived, midnight and next-day reminders passed.");
        }
        [STAThread] public static int Main() {
            output=Path.GetDirectoryName(System.Reflection.Assembly.GetExecutingAssembly().Location);
            folder=Path.Combine(output,"tests-"+Guid.NewGuid().ToString("N"));
            try {
                Verify(typeof(Store).Assembly!=typeof(Tests).Assembly,"test the compiled Windows executable");
                Domain();ContentChecks();
                var app=Program.BuildApp();
                Education();Windows();LibraryControls();Surfaces();Coding();DailyReminders();app.Shutdown();
                Console.WriteLine("PASS "+checks+" assertions");return 0;
            } catch(Exception e){Console.WriteLine(e);Environment.Exit(1);return 1;}
        }
    }
}
