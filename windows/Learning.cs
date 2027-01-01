using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Input;
using System.Windows.Threading;
using System.Windows.Automation;
using System.Diagnostics;
using System.IO;

namespace ProBoo {
    public sealed class Learning:Glass {
        internal readonly Courses Book;
        internal Lesson Current;
        List<Lesson> track;
        bool ml,saved,quiet,reading;
        string chapter;
        readonly TextBox search=Input("Find a topic or number");
        readonly TextBlock summary=Txt("",13,Soft),number=Txt("",13,Dim,true);
        readonly StackPanel tabs=Row(),list=Col(),sheet=Col(),tools=Row();
        readonly ScrollViewer sidebar,scroll;
        readonly Border meter=new Border{Background=Fade(Mint,Blue),HorizontalAlignment=HorizontalAlignment.Left,CornerRadius=new CornerRadius(3)};
        readonly Border rail=Rim(null,Paint("#22B3DBFF"),Paint(Clear),4);
        readonly Button prev,next,star,finish;
        readonly DockPanel footer;
        readonly HashSet<string> open=new HashSet<string>();
        public Learning(Controller host):base(host) {
            Book=new Courses(host.Testing?Environment.GetEnvironmentVariable("PROBOO_TEST_COURSE"):
                System.IO.Path.Combine(System.IO.Path.GetDirectoryName(Db.PathName),"python.proboo"));
            Title="Learn";
            Width=Math.Min(1210,SystemParameters.WorkArea.Width-24);Height=Math.Min(830,SystemParameters.WorkArea.Height-26);
            MinWidth=Math.Min(900,Width);MinHeight=Math.Min(550,Height);
            var root=Ocean();Content=root;
            var panel=Put(root,new DockPanel{Margin=new Thickness(21,15,20,19)});
            var head=Docked(panel,Gap(new DockPanel(),2,0,0,16),Dock.Top);
            Docked(head,Row(Gap(Btn("Reading list",Reading,"\uE736"),0,0,12),
                IconButton("\uE921","Minimize",()=>WindowState=WindowState.Minimized),
                IconButton("\uE922","Maximize or restore",()=>WindowState=WindowState==WindowState.Maximized?WindowState.Normal:WindowState.Maximized),
                IconButton(CloseIcon,"Close",Close)),Dock.Right);
            Docked(head,Row(new Image{Source=Host.Logo,Width=33,Height=33},Gap(Txt("Learn",23,White,true),10,0,32),tabs),Dock.Left);
            Drag(this,Put(head,new Border{Background=Brushes.Transparent}));
            var side=new DockPanel();
            var frame=Docked(panel,Gap(Card(side,15),0,0,18),Dock.Left);
            frame.Width=300;frame.Background=Fade("#9D162B49","#8514213A",85);
            var progress=Docked(side,Gap(new DockPanel(),3,1,0,9),Dock.Top);
            star=Docked(progress,IconButton(StarIcon,"Saved lessons",()=>{saved=!saved;Index(false);},Mint,30),Dock.Right);
            Put(progress,summary);
            rail.Height=6;rail.Child=meter;
            rail.SizeChanged+=delegate{Progress();};
            Docked(side,Gap(rail,4,0,4,15),Dock.Top);
            search.Padding=new Thickness(32,9,32,9);
            var finder=Docked(side,Gap(new Grid(),0,0,0,12),Dock.Top);
            Put(finder,search);
            var lens=Put(finder,Gap(Ico("\uE721",14,Dim),11));lens.HorizontalAlignment=HorizontalAlignment.Left;lens.IsHitTestVisible=false;
            var clear=Put(finder,Gap(IconButton(CloseIcon,"Clear search",search.Clear,Soft,28,11),0,0,4));
            clear.HorizontalAlignment=HorizontalAlignment.Right;clear.Visibility=Visibility.Collapsed;
            sidebar=Put(side,Scroll(list));
            var content=Put(panel,new DockPanel());
            footer=Docked(content,Gap(new DockPanel(),7,15,6),Dock.Bottom);
            prev=Docked(footer,Btn("Previous",()=>Step(-1),"\uE76B"),Dock.Left);
            next=Docked(footer,Btn("Next lesson",()=>Step(1),"\uE76C",true),Dock.Right);
            finish=Put(footer,Btn("Mark complete",Complete));
            finish.HorizontalAlignment=HorizontalAlignment.Center;
            var top=Docked(content,Gap(new DockPanel(),7,0,6,11),Dock.Top);
            Docked(top,tools,Dock.Right);Put(top,number);
            scroll=Put(content,Scroll(Gap(sheet,7,0,13,6)));
            search.TextChanged+=delegate {
                clear.Visibility=search.Text==""?Visibility.Collapsed:Visibility.Visible;
                if(!quiet)Index(false);
            };
            PreviewKeyDown+=(s,e)=>{
                if(e.Key==Key.Escape && search.Text!=""){search.Clear();e.Handled=true;}
                else if(e.Key==Key.F && Keyboard.Modifiers==ModifierKeys.Control){search.Focus();search.SelectAll();e.Handled=true;}
                else if(e.Key==Key.Escape && reading){Render();e.Handled=true;}
                else if(Keyboard.Modifiers==ModifierKeys.Alt && !reading && (e.SystemKey==Key.Left || e.SystemKey==Key.Right)){
                    Step(e.SystemKey==Key.Left?-1:1);e.Handled=true;
                }
            };
            Switch(Db.Data.LastTrack=="ML",false);
            Loaded+=delegate { Reveal(); };
        }
        void Switch(bool machine,bool save=true) {
            ml=machine;track=ml?Book.ML:Book.Python;saved=false;
            string last=ml?Db.Data.LastML:Db.Data.LastPython;
            quiet=true;search.Clear();quiet=false;open.Clear();
            tabs.Children.Clear();
            Put(tabs,Tab("Python",!ml,()=>Switch(false)));
            Put(tabs,Gap(Tab("Machine learning",ml,()=>Switch(true)),7));
            Select(track.FirstOrDefault(t=>t.Id==last)??track[0],save);
        }
        void Select(Lesson topic,bool save=true) {
            Current=topic;chapter=topic.Group;
            if(save)Host.Update(d=>{d.LastTrack=ml?"ML":"Python";if(ml)d.LastML=topic.Id;else d.LastPython=topic.Id;});
            open.Clear();open.Add(chapter);
            Index(true);Render();
        }
        void Step(int delta) {
            int position=track.IndexOf(Current)+delta;
            if(position<0 || position>=track.Count)return;
            saved=false;quiet=true;search.Clear();quiet=false;
            Select(track[position]);
        }
        void Progress() {
            if(track==null)return;
            int n=track.Count(t=>Db.Data.LessonsDone.Contains(t.Id));
            summary.Text=saved?track.Count(t=>Db.Data.SavedLessons.Contains(t.Id))+" saved   ·   Show all  →":n+" of "+track.Count+" lessons complete";
            meter.Width=Math.Max(0,rail.ActualWidth-2)*n/track.Count;
            star.Content=Ico(saved?StarOn:StarIcon,16,saved?Mint:Soft);
            star.ToolTip=saved?"Show all lessons":"Show saved lessons";
        }
        Button Line(string label,Action action,bool active,bool major) {
            var item=Btn(label,action);
            item.HorizontalAlignment=item.HorizontalContentAlignment=HorizontalAlignment.Stretch;
            item.Padding=Pad(9,major?10:7);
            item.Background=active?Fade("#3457CABF","#233D92BF"):Paint(Clear);
            item.BorderBrush=Paint(active?"#5DE5FFF6":Clear);
            item.FontSize=13;item.ToolTip=label;
            return item;
        }
        void Index(bool reveal) {
            Progress();list.Children.Clear();
            string q=search.Text.Trim();
            bool filter=q.Length>0 || saved;
            var results=track.Where(t=>(!saved||Db.Data.SavedLessons.Contains(t.Id)) &&
                (t.Number+" "+t.Title+" "+t.Group).IndexOf(q,StringComparison.OrdinalIgnoreCase)>=0);
            int groupNo=0;
            foreach(var group in track.GroupBy(t=>t.Group)){
                ++groupNo;
                string name=group.Key;
                var found=results.Where(t=>t.Group==name).ToList();
                if(found.Count==0)continue;
                bool expanded=open.Contains(name)||filter;
                var section=Put(list,Gap(Line(name,()=>{
                    if(!open.Remove(name))open.Add(name);
                    Index(false);
                },false,true),0,3,4));
                var row=new DockPanel();
                Docked(row,Gap(Ico(expanded?"\uE70D":"\uE76C",10,Dim),5),Dock.Right);
                Docked(row,Gap(Txt(groupNo.ToString("00"),12,chapter==name?Mint:Dim,true),0,0,10),Dock.Left);
                var heading=Put(row,Para(name,13,chapter==name?Mint:White));heading.FontWeight=FontWeights.SemiBold;
                section.Content=row;section.IsHitTestVisible=!filter;
                if(!expanded)continue;
                foreach(var lesson in found) {
                    var l=lesson;
                    var button=Put(list,Gap(Line(l.Title,()=>Select(l),l==Current,false),4,1,4,1));
                    button.Tag=l;
                    var entry=new DockPanel();
                    if(Db.Data.LessonsDone.Contains(l.Id))Docked(entry,Gap(Ico(Check,12,Mint),4),Dock.Right);
                    if(Db.Data.SavedLessons.Contains(l.Id))Docked(entry,Gap(Ico(StarOn,12,Lilac),4),Dock.Right);
                    Docked(entry,Gap(Txt(l.Number,12,l==Current?Mint:Dim),0,0,9),Dock.Left);
                    Put(entry,Para(l.Title,13,l==Current?White:Soft));button.Content=entry;
                }
            }
            if(list.Children.Count==0)Put(list,Gap(Para(q!=""?"No matching topics. Try a title or chapter number.":"Use the star beside a lesson to save it here.",14),8,16));
            if(reveal)Reveal();else if(filter)sidebar.ScrollToTop();
        }
        void Reveal(){
            var choice=list.Children.OfType<Button>().FirstOrDefault(b=>b.Tag==Current);
            if(choice!=null)Dispatcher.BeginInvoke(DispatcherPriority.Loaded,new Action(()=>{
                if(choice.IsLoaded && choice.Tag==Current)choice.BringIntoView();
            }));
        }
        static void Toggle(List<string> items,string id){if(!items.Remove(id))items.Add(id);}
        void Complete(){Host.Update(d=>Toggle(d.LessonsDone,Current.Id));Index(false);Controls();}
        void Controls() {
            bool done=Db.Data.LessonsDone.Contains(Current.Id),marked=Db.Data.SavedLessons.Contains(Current.Id);
            finish.Content=Row(Ico(done?Check:"\uEA3A",15,done?Mint:Soft),Gap(Txt(done?"Completed":"Mark complete",13,done?Mint:White,true),7));
            AutomationProperties.SetName(finish,done?"Completed":"Mark complete");
            finish.ToolTip=done?"Mark this lesson incomplete":"Count this lesson toward your progress";
            int i=track.IndexOf(Current);
            prev.IsEnabled=i>0;next.IsEnabled=i+1<track.Count;
            number.Text=(ml?"ML":"Python")+"     /     "+Current.Group+"     /     "+Current.Number;
            tools.Children.Clear();
            if(Current.Source!=null)Put(tools,Gap(Tab("Page "+Current.First,false,()=>Page(Current.First)),0,0,6));
            Put(tools,IconButton(marked?StarOn:StarIcon,marked?"Remove bookmark":"Bookmark",()=>{
                Host.Update(d=>Toggle(d.SavedLessons,Current.Id));Controls();Index(false);
            },marked?Mint:Soft));
        }
        void Reset(bool lesson) {
            reading=!lesson;
            sheet.Children.Clear();tools.Children.Clear();scroll.ScrollToTop();
            footer.Visibility=lesson?Visibility.Visible:Visibility.Collapsed;
            if(!lesson)Put(tools,Tab("Back to lesson",true,Render));
        }
        void Render() {
            Reset(true);Controls();
            if(!ml && Book.Warning!=null)Put(sheet,Gap(Para(Book.Warning,13,Red),0,0,0,15));
            Heading(Current.Title);
            if(Current.Source==null)Lab(Current);
            else {
                Put(sheet,Gap(Txt("CodeWithNishchal   ·   Python notes   /   pp. "+Current.First+"–"+Current.Last,13,Blue),0,0,0,13));
                bool first=true;
                foreach(var node in Current.Source.Elements()) {
                    var text=node.Value;
                    switch(node.Name.LocalName) {
                        case "img":Picture(text,false);break;
                        case "code":Snippet(text,null);break;
                        case "tip":Hint(text);break;
                        case "heading":
                            if(!first || !Char.IsDigit(text[0])) {
                                var h=Put(sheet,Gap(Para(text,18,Blue),0,9,0,7));h.FontWeight=FontWeights.SemiBold;
                            }
                            break;
                        default:
                            if(text.Contains("   ·   ")) {
                                var table=Rim(Para(text,14,White),Paint("#24183655"),Paint("#2E729EC4"),8,9);
                                Put(sheet,Gap(table,0,0,0,4));
                            } else Paragraph(text);
                            break;
                    }
                    first=false;
                }
                Practice(Current);
                var bonus=Current.Lab;
                var more=Put(sheet,Gap(Btn("Chapter lab",()=>{}, "\uE943"),0,10));
                var extra=Put(sheet,Col());
                more.Click+=delegate {
                    if(extra.Children.Count>0){extra.Children.Clear();return;}
                    Put(extra,Gap(Para(bonus.Title,19,Mint),0,14,0,10));
                    Put(extra,Para(bonus.Body,15,White));
                    Put(extra,Example(bonus.Code,bonus.Output));
                    Put(extra,Gap(Para(bonus.Tip,14,Blue),0,5,0,12));Put(extra,Review(bonus));
                };
            }
            if(IsVisible && !Host.Testing)Motion.Enter(sheet,5,135);
        }
        void Heading(string value) {
            var h=Put(sheet,Gap(Para(value,29,White),0,0,0,13));h.FontWeight=FontWeights.SemiBold;h.LineHeight=36;
        }
        void Paragraph(string value){ Put(sheet,Gap(Para(value,16,"#DDE7F7"),0,0,0,11)); }
        void Hint(string text) {
            var row=new DockPanel();
            Docked(row,Gap(Ico("\uEA80",18,Mint),0,2,12),Dock.Left);
            Put(row,Para(text,14,"#D1F7ED"));
            Put(sheet,Gap(Rim(row,Fade("#213CDAC1","#121291A2"),Paint("#3765E0D7"),15,15),0,3,0,16));
        }
        void Lab(Lesson l) {
            Paragraph(l.Body);Snippet(l.Code,l.Output);Hint(l.Tip);Practice(l);
        }
        void Snippet(string code,string output){Put(sheet,Example(code,output));}
        Border Example(string code,string output) {
            var panel=Col();
            var head=Put(panel,Gap(new DockPanel(),0,0,0,8));
            var field=Input("Python example",code,true);field.IsReadOnly=true;
            field.FontFamily=new FontFamily("Cascadia Mono, Consolas");field.FontSize=14;
            field.Background=field.BorderBrush=Paint(Clear);field.BorderThickness=new Thickness(0);field.Padding=new Thickness(0);
            field.Foreground=Paint("#D4E9FF");field.TextWrapping=TextWrapping.Wrap;
            field.VerticalScrollBarVisibility=ScrollBarVisibility.Disabled;
            var status=Txt("PYTHON   /   3",11,Blue,true);
            var copy=Docked(head,Btn("Copy code",()=>{
                try {Clipboard.SetText(code);status.Text="COPIED";}
                catch(System.Runtime.InteropServices.ExternalException){status.Text="SELECT CODE AND PRESS CTRL+C";}
                catch(UnauthorizedAccessException){status.Text="CLIPBOARD UNAVAILABLE";}
            }),Dock.Right);
            copy.Padding=Pad(10,5);copy.FontSize=12;Put(head,status);Put(panel,field);
            if(output!=null) {
                Put(panel,Gap(new Border{Height=1,Background=Paint("#30C7E3FF")},0,14,0,13));
                Put(panel,Txt("EXAMPLE OUTPUT",11,Mint,true));
                var result=Put(panel,Gap(Para(output,14,"#A3EEDC"),0,6));result.FontFamily=field.FontFamily;
            }
            return Gap(Rim(panel,Fade("#DD071123","#D70B1528"),Paint("#47558FB6"),17,17),0,5,0,14);
        }
        Border Review(Lesson lesson) {
            var panel=Col(Txt("QUICK CHECK",11,Lilac,true),Gap(Para(lesson.Question,16,White),0,7,0,12));
            var answer=Gap(Para(lesson.Answer,15,"#E0E6FA"),0,13);
            answer.Visibility=Visibility.Collapsed;
            var bar=Put(panel,new WrapPanel());
            Button reveal=null,save=null;
            reveal=Put(bar,Gap(Btn("Show answer",()=>{
                bool show=answer.Visibility!=Visibility.Visible;
                answer.Visibility=show?Visibility.Visible:Visibility.Collapsed;
                reveal.Content=show?"Hide answer":"Show answer";
                AutomationProperties.SetName(reveal,reveal.Content.ToString());
            }),0,0,8,3));
            Func<bool> exists=()=>Db.Data.Records.Any(r=>!r.Deleted && r.Seed=="lesson/"+lesson.Id);
            Action check=()=>{save.IsEnabled=!exists();save.Content=save.IsEnabled?"Save study card":"Saved to study cards";};
            save=Put(bar,Btn("Save study card",()=>{
                if(!exists()) Host.Update(d=>d.SaveRecord(new StudyRecord{Title=lesson.Question,Details=lesson.Answer,
                    Topic=(ml?"ML":"Python")+" · "+lesson.Group,Seed="lesson/"+lesson.Id}));
                check();
            }));
            check();Put(panel,answer);
            return Gap(Card(panel,17),0,0,0,14);
        }
        void Practice(Lesson l) {
            if(l.Source!=null)Hint("Chapter tip   ·   "+l.Lab.Tip);
            Put(sheet,Review(l));
            var panel=Col(Txt("PRACTICE",11,Blue,true),Gap(Para(l.Exercise,15,White),0,7,0,12));
            Put(panel,Btn("Create practice task",()=>Host.EditItem(Kind.Tasks,null,false,new Entry{
                Kind=Kind.Tasks,Title="Practice "+l.Title,Body=l.Exercise,Project=ml?"Machine learning":"Python",Dated=true
            },this),Add));
            Put(sheet,Card(panel,17));
        }
        void Picture(string name,bool full) {
            var image=Book.Image(name);
            if(image==null){Put(sheet,Para("This image is unavailable. Rebuild the local notes pack.",14,Red));return;}
            var picture=new Image{Source=image,Stretch=Stretch.Uniform,StretchDirection=StretchDirection.DownOnly,
                MaxWidth=full?1150:730,HorizontalAlignment=HorizontalAlignment.Left};
            RenderOptions.SetBitmapScalingMode(picture,BitmapScalingMode.HighQuality);
            Put(sheet,Gap(picture,0,3,0,14));
        }
        void Page(int n) {
            Reset(false);number.Text="Python   /   Original page "+n+" of 365";
            var back=Put(tools,IconButton("\uE76B","Previous page",()=>Page(n-1)));
            var forward=Put(tools,IconButton("\uE76C","Next page",()=>Page(n+1)));
            back.IsEnabled=n>11;forward.IsEnabled=n<365;
            Picture("pages/"+n+".jpg",true);
        }
        void Reading() {
            Reset(false);number.Text="Reference shelf   /   Python and machine learning";
            Heading("Reading list");
            Paragraph("Start with An Introduction to Statistical Learning for Python labs. Use the Stanford notes for theory and Dive into Deep Learning for neural networks. Links open in your browser.");
            Hint("The examples use Python 3.10, NumPy 2.2, pandas 2.3 and scikit-learn 1.7. Copy a block into a fresh script. Your output can vary with the environment.");
            using(var stream=typeof(Courses).Assembly.GetManifestResourceStream("Reading.txt"))
            using(var reader=new StreamReader(stream)) {
                string line;
                while((line=reader.ReadLine())!=null) {
                    if(line=="")continue;
                    string[] parts=line.Split('|');string link=parts[2];
                    var item=Put(sheet,Gap(Btn(parts[1],()=>{
                        try{Process.Start(new ProcessStartInfo(link){UseShellExecute=true});}
                        catch(Exception){new ChoiceDialog(Host,"Browser unavailable","Open this address in a browser.",link,"Close",null,"\uE774",false).Run(this);}
                    }),0,0,0,9));
                    var row=new DockPanel();
                    Docked(row,Gap(Ico("\uE8A7",14,Dim),12),Dock.Right);
                    Docked(row,Gap(Txt(parts[0],11,Mint,true),0,0,12),Dock.Left);
                    Put(row,Para(parts[1],14,White));item.Content=row;item.ToolTip=link;
                    item.HorizontalAlignment=item.HorizontalContentAlignment=HorizontalAlignment.Stretch;
                }
            }
        }
    }
}
