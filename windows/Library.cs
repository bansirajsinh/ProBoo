using System;
using System.IO;
using System.Collections.Generic;
using System.Linq;
using System.Reflection;
using System.Windows;
using System.Windows.Input;
using System.Windows.Controls;
using System.Windows.Media;

namespace ProBoo {
    public class Idea {
        public int Id,Minutes;
        public string Title,Body,Topic;
        public bool Workday;
        public Entry Draft(Kind kind,bool workday,DateTime now) {
            bool office=workday && Workday && Minutes>=600 && Minutes<1020;
            var date=now.Date;
            if(kind==Kind.Tasks) {
                if(date.AddMinutes(Minutes)<=now)date=date.AddDays(1);
                while(office && (date.DayOfWeek==DayOfWeek.Saturday || date.DayOfWeek==DayOfWeek.Sunday))
                    date=date.AddDays(1);
            }
            return new Entry {Kind=kind,Title=Title,Body=Body,Date=date,Dated=true,HasTime=true,
                Remind=true,Minutes=Minutes,Days=office && kind==Kind.Habits?62:127};
        }
        public string Time { get {return DateTime.Today.AddMinutes(Minutes).ToString("h:mm tt",System.Globalization.CultureInfo.InvariantCulture);} }
    }
    public class Reading {
        public string Type,Body,Author,Book;
        public string Display { get {return Type=="Q"?"“"+Body+"”":Body;} }
        public string Credit { get {return (Type=="R"?"Reflection on ":"")+Author+"  ·  "+Book;} }
        public Entry Note(DateTime when) {
            return new Entry{Kind=Kind.Notes,Title="Daily motivation · "+when.ToString("MMM d"),
                Dated=true, Date=when.Date, Body=Display+"\r\n\r\n"+Credit};
        }
    }
    public static class Library {
        public static readonly List<Idea> Ideas=new List<Idea>();
        public static readonly List<Reading> Readings=new List<Reading>();
        static Library() {
            using(var file=Assembly.GetExecutingAssembly().GetManifestResourceStream("Content.tsv"))
            using(var reader=new StreamReader(file)) {
                string row;
                while((row=reader.ReadLine())!=null) {
                    var v=row.Split('\t');
                    if(v[0]=="I")Ideas.Add(new Idea{Id=int.Parse(v[1]),Title=v[2],Body=v[3],Minutes=int.Parse(v[4]),
                        Topic=v[5],Workday=v[6]=="1"});
                    else Readings.Add(new Reading{Type=v[0],Body=v[1],Author=v[2],Book=v[3]});
                }
            }
        }
        public static IEnumerable<Idea> Match(string section,string query) {
            string text=query.Trim();
            if(text!="") return Ideas.Where(a=>a.Id.ToString()==text ||
                (a.Title+" "+a.Body+" "+a.Topic).IndexOf(text,StringComparison.OrdinalIgnoreCase)>=0);
            if(section=="Workday") return Ideas.Where(a=>a.Workday).OrderBy(a=>a.Minutes);
            if(section=="All 150")return Ideas.Take(150);
            if(section=="Top 15")return Ideas.Skip(170);
            return Ideas.Skip(150).Take(20);
        }
        public static long Slot(DateTime now) {
            return (long)(now.Date-new DateTime(1970,1,1)).Days*2+(now.Hour<8?-1:now.Hour<20?0:1);
        }
        public static Reading Current(DateTime now) {
            int count=Readings.Count;
            return Readings[(int)((Slot(now)%count+count)%count)];
        }
        public static bool AlertDue(Collection data,DateTime now) {
            return data.DailyAlerts && (now.Hour==8 || now.Hour==20) && now.Minute<15 && data.LastReading<Slot(now);
        }
    }
    public class RoutineShelf : Glass {
        readonly TextBox query=Input("Search all 185 ideas");
        readonly StackPanel choices=Row(), categories=Row(), rows=Col();
        readonly ScrollViewer scroll;
        readonly TextBlock summary=Txt("",14,Soft);
        readonly DockPanel footer=new DockPanel();
        const int pageSize=10;
        string category="Workday";
        int page;
        Kind kind;
        public RoutineShelf(Controller host,Kind initial):base(host) {
            kind=initial==Kind.Tasks?Kind.Tasks:Kind.Habits;
            Title="Routine library";WindowStartupLocation=WindowStartupLocation.CenterOwner;ShowInTaskbar=false;
            Width=Math.Min(846,SystemParameters.WorkArea.Width-30);
            Height=Math.Min(782,SystemParameters.WorkArea.Height-26);
            MinWidth=Math.Min(655,Width);MinHeight=Math.Min(465,Height);
            var root=Ocean();Content=root;
            var panel=Put(root,new DockPanel{Margin=new Thickness(26,20,26,18)});
            var bar=Docked(panel,Gap(new DockPanel(),0,0,0,19),Dock.Top);
            Docked(bar,IconButton(CloseIcon,"Close library",Close),Dock.Right);
            Drag(this,Put(bar,new Border{Background=Brushes.Transparent,Child=Row(Ico("\uE8F1",21,Mint),Gap(Txt(Title,27,White,true),12))}));
            var tools=Docked(panel,new DockPanel(),Dock.Top);
            Docked(tools,Gap(choices,0,0,20),Dock.Left);
            Put(tools,query);
            Docked(panel,Gap(categories,0,16,0,12),Dock.Top);
            Docked(panel,Gap(summary,0,0,0,14),Dock.Top);
            Docked(panel,Gap(footer,0,10,0,0),Dock.Bottom);
            scroll=Put(panel,Scroll(rows));
            query.TextChanged+=delegate { page=0;Render(); };
            PreviewKeyDown+=(o,e)=>{
                if(e.Key==Key.Escape) {if(query.Text!="")query.Clear();else Close();e.Handled=true;}
                if(e.Key==Key.F && Keyboard.Modifiers==ModifierKeys.Control) {query.Focus();query.SelectAll();e.Handled=true;}
            };
            Render();
        }
        void Switch(string section) {
            category=section;page=0;
            if(query.Text!="") query.Clear();else Render();
        }
        void Render() {
            choices.Children.Clear();categories.Children.Clear();rows.Children.Clear();footer.Children.Clear();
            bool searching=!String.IsNullOrWhiteSpace(query.Text);
            foreach(var k in new[]{Kind.Habits,Kind.Tasks}) {
                var selected=k;
                Put(choices,Gap(Tab(k.ToString(),kind==k,()=>{kind=selected;Render();}),0,0,8));
            }
            foreach(var label in new[]{"Workday","All 150","Top 15","Questions"}) {
                string section=label;
                Put(categories,Gap(Tab(label,!searching && label==category,()=>Switch(section)),0,0,8));
            }
            if(searching)Put(categories,Btn("Clear search",()=>query.Clear(),CloseIcon));
            var matches=Library.Match(category,query.Text).ToList();
            bool office=!searching && category=="Workday";
            summary.Text=searching?matches.Count+" matching ideas  ·  Search by title, topic or number":
                office?"Work from home   ·   10 AM – 5 PM   ·   "+(kind==Kind.Habits?"Weekday habits during work hours":"One-time tasks at the next available time"):
                matches.Count+" ideas   ·   Choose + to adjust the time and reminder before saving.";
            if(matches.Count==0) Put(rows,Card(Para("No matching ideas. Try another keyword or clear your search.")));
            var names=new HashSet<string>(Db.Data.Entries.Where(e=>!e.Deleted && e.Kind==kind && !e.IsDone).Select(e=>e.Title),StringComparer.OrdinalIgnoreCase);
            foreach(var idea in matches.Skip(page*pageSize).Take(pageSize)) {
                var a=idea;
                var row=new DockPanel();
                var add=IconButton(Add,"Add "+a.Title,()=>Pick(a,office),Mint,39,18);
                add.Background=Paint("#2756D8C6");add.BorderBrush=Paint("#498FFADD");
                Docked(row,Gap(add,18),Dock.Right);
                var text=Put(row,Col());
                Put(text,Txt(a.Time+"    ·    "+a.Topic+(names.Contains(a.Title)?"    ·    Already in "+kind.ToString().ToLowerInvariant():""),12,Mint,true));
                var title=Put(text,Gap(Para(a.Title,17,White),0,4));title.FontWeight=FontWeights.SemiBold;
                Put(text,Gap(Para(a.Body,14,Soft),0,5));
                Put(rows,Gap(Card(row,15),0,0,11,12));
            }
            int pages=Math.Max(1,(matches.Count+pageSize-1)/pageSize);
            Docked(footer,Btn("Previous",()=>{if(page>0){page--;Render();}},"\uE76B"),Dock.Left).IsEnabled=page>0;
            Docked(footer,Btn("Next",()=>{if(page+1<pages){page++;Render();}},"\uE76C"),Dock.Right).IsEnabled=page+1<pages;
            Put(footer,Txt("Page "+(page+1)+" of "+pages,13,Soft)).HorizontalAlignment=HorizontalAlignment.Center;
            scroll.ScrollToTop();
            if(IsVisible && !Host.Testing && !query.IsKeyboardFocusWithin)Motion.Enter(rows,6,150);
        }
        void Pick(Idea idea,bool workday) {
            var draft=idea.Draft(kind,workday,DateTime.Now);
            Host.EditItem(kind,null,false,draft,this);
            Action showSaved=()=>{
                if(!IsVisible || Db.Data.Get(draft.Id)==null)return;
                double offset=scroll.VerticalOffset;
                Render();scroll.ScrollToVerticalOffset(offset);
                summary.Text="Saved to "+kind+"   ·   "+Db.Data.Get(draft.Id).Name;
            };
            if(Host.CurrentEditor==null)showSaved();
            else Host.CurrentEditor.Closed+=delegate {showSaved();};
        }
    }
}
