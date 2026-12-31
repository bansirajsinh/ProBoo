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
                dc.DrawRectangle(new LinearGradientBrush(stops,24),null,new Rect(0,0,1150,460));
                int i=0;
                foreach(Kind kind in Enum.GetValues(typeof(Kind))) {
                    var w=host.Windows[kind+"/"];w.Width=350;w.Height=380;Layout(w);
                    var snap=new RenderTargetBitmap(350,380,96,96,PixelFormats.Pbgra32);
                    snap.Render(w);
                    dc.DrawImage(snap,new Rect(30+370*i++,40,350,380));
                }
            }
            var picture=new RenderTargetBitmap(1150,460,96,96,PixelFormats.Pbgra32);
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
                WidgetPreview(host);
                foreach(Kind kind in Enum.GetValues(typeof(Kind))) WidgetOperations(host,kind);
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
                Domain();
                var app=Program.BuildApp();
                Windows();app.Shutdown();
                Console.WriteLine("PASS "+checks+" assertions");return 0;
            } catch(Exception e){Console.WriteLine(e);return 1;}
        }
    }
}
