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
            host.ConfirmRemoval=prompt=>false;
            Click(sticky,"Move to Trash");Verify(!db.Data.Get(item.Id).Deleted,"cancel "+noun+" deletion");
            host.ConfirmRemoval=prompt=>prompt.Contains(name+" edited");
            Click(sticky,"Move to Trash");
            Verify(!host.Windows.ContainsKey(key) && !Has(widget,name+" edited"),"remove from "+noun+" sticky");
            host.Open(kind);Click(main,"Trash");Click(main,"Restore");
            Verify(Has(widget,name+" edited"),"restore "+noun+" to list widget");
            int index=db.Data.Browse(kind,"All","",DateTime.Today).ToList().FindIndex(a=>a.Id==item.Id);
            Click(widget,"Move to Trash",index);
            Verify(Has(main,name+" edited"),"trashed "+noun+" appears in workspace");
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
                Verify(Field(edit,"Task title").Text==journal.Title && Field(edit,"9:00").Text=="9:30","evening task prefill");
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
                Capture(main,"Notes");Click(main,"Add Notes widget");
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
        [STAThread] public static int Main() {
            output=Path.GetDirectoryName(System.Reflection.Assembly.GetExecutingAssembly().Location);
            folder=Path.Combine(output,"tests-"+Guid.NewGuid().ToString("N"));
            try {
                Verify(typeof(Store).Assembly!=typeof(Tests).Assembly,"test the compiled Windows executable");
                Domain();ContentChecks();
                var app=Program.BuildApp();
                Windows();LibraryControls();app.Shutdown();
                Console.WriteLine("PASS "+checks+" assertions");return 0;
            } catch(Exception e){Console.WriteLine(e);return 1;}
        }
    }
}
