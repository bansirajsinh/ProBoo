using System;
using System.Collections.Generic;
using System.Globalization;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Media;

namespace ProBoo {
    public sealed class Studio:Glass {
        readonly StackPanel tabs=Row(),actions=Row(),focus=Col();
        readonly TextBox query=Input("Search projects and tasks");
        readonly Grid work=new Grid();
        readonly TextBlock clock=Txt("",26,Mint,true);
        readonly TextBlock info=Txt("",13,Soft);
        readonly StackPanel top=Col();
        readonly string[] sections={"Project board","Study cards","ML experiments"};
        readonly string[] states={"To do","In progress","Done"};
        int section,minutes=50;
        bool trash;
        DateTime nextReview=DateTime.MaxValue;
        string revealed,dragged;
        internal RecordEditor Form;
        public Studio(Controller host):base(host) {
            Title="Projects & study";
            Width=Math.Min(1150,SystemParameters.WorkArea.Width-28);Height=Math.Min(804,SystemParameters.WorkArea.Height-30);
            MinWidth=Math.Min(915,Width);MinHeight=Math.Min(558,Height);
            var root=Ocean();Content=root;
            var page=Put(root,new DockPanel{Margin=new Thickness(26,18,26,22)});
            var header=Docked(page,Gap(new DockPanel(),0,0,0,17),Dock.Top);
            Docked(header,Row(
                IconButton("\uE921","Minimize",()=>WindowState=WindowState.Minimized),
                IconButton("\uE922","Maximize or restore",()=>WindowState=WindowState==WindowState.Maximized?WindowState.Normal:WindowState.Maximized),
                IconButton(CloseIcon,"Close",Close)),Dock.Right);
            Drag(this,Put(header,new Border{Background=Brushes.Transparent,Child=Row(
                new Image{Source=host.Logo,Width=34,Height=34},Gap(Txt(Title,23,White,true),11),Gap(info,19))}));
            Docked(page,Gap(focus,0,0,0,17),Dock.Top);
            var nav=Docked(page,Gap(new DockPanel(),0,0,0,15),Dock.Top);
            Docked(nav,actions,Dock.Right);Put(nav,tabs);
            var tools=Docked(page,Gap(new DockPanel(),0,0,0,16),Dock.Top);
            query.Width=280;query.Padding=Pad(13,8);
            Docked(tools,query,Dock.Right);
            Put(tools,top);top.VerticalAlignment=VerticalAlignment.Center;
            Put(page,work);
            query.TextChanged+=delegate { Draw(); };
            StateChanged+=delegate {if(WindowState!=WindowState.Minimized)Refresh();};
            PreviewKeyDown+=(s,e)=>{
                if(e.Key==Key.Escape && query.Text!=""){query.Clear();e.Handled=true;}
                else if(e.Key==Key.F && Keyboard.Modifiers==ModifierKeys.Control){query.Focus();query.SelectAll();e.Handled=true;}
            };
            Refresh();
        }
        internal void SetTime(string value) {clock.Text=value;}
        internal void Refresh() {
            if(clock.Parent is Panel)((Panel)clock.Parent).Children.Remove(clock);
            focus.Children.Clear();actions.Children.Clear();tabs.Children.Clear();
            var current=Db.Data.Focus;
            var line=new DockPanel();
            info.Text=Db.Data.MinutesOn(DateTime.Today)+" min focused today";
            if(current==null) {
                var bar=Row();
                foreach(int value in new[]{25,50,90}) {
                    int n=value;
                    Put(bar,Gap(Tab(n+" min",minutes==n,()=>{minutes=n;Refresh();}),0,0,5));
                }
                Put(bar,Gap(Btn("Start focus",()=>Host.BeginFocus(null,minutes,false),"\uE768",true),6));
                Docked(line,bar,Dock.Right);
                Put(line,Col(Txt("Deep work",18,Mint,true),Gap(Txt("Start a study session or use ▶ on a task below.",13,Soft),0,5)));
            } else {
                bool paused=current.PausedSeconds>0;
                var bar=Row(clock,Gap(Btn(paused?"Resume":"Pause",()=>Host.Update(d=>d.Focus.PauseOrResume(DateTime.UtcNow)),
                    paused?"\uE768":"\uE769"),17),Gap(Btn("Stop",()=>{
                        if(new ChoiceDialog(Host,"Stop this session?","Only completed focus sessions count toward today’s minutes.",current.Title,
                            "Stop session","Keep going","\uE71A",true).Run(this) && Db.Data.Focus!=null &&
                            Db.Data.Focus.UntilUtc==current.UntilUtc)Host.Update(d=>d.Focus=null);
                    }),9));
                Docked(line,bar,Dock.Right);
                Put(line,Col(Txt(current.Title,18,Mint,true),Gap(Txt((paused?"Paused   ·   ":"")+current.Minutes+
                    (current.Break?" minute break":" minute focus session"),13,Soft),0,5)));
            }
            Put(focus,Rim(line,Fade("#423A837F","#322B4370"),Fade("#8DE0F8ED","#51445891"),20,17));
            for(int i=0;i<sections.Length;i++){
                int n=i;
                Put(tabs,Gap(Tab(sections[n],section==n,()=>{
                    section=n;trash=false;revealed=null;query.Clear();Refresh();Animate();
                }),0,0,7));
            }
            if(section==0) {
                Put(actions,Btn("New task",()=>Host.EditItem(Kind.Tasks,null,false,null,this),Add,true));
            } else {
                Put(actions,Gap(Tab("Trash",trash,()=>{trash=!trash;query.Clear();Refresh();Animate();}),0,0,8));
                bool run=section==2;
                Put(actions,Btn(run?"Log experiment":"New card",()=>EditRecord(new StudyRecord{Experiment=run}),Add,true));
            }
            query.Tag=new[]{"Search projects and tasks","Search cards and topics","Search models, datasets or metrics"}[section];
            System.Windows.Automation.AutomationProperties.SetName(query,(string)query.Tag);
            Draw();
        }
        void Animate(){if(!Host.Testing)Motion.Enter(work,7,165);}
        bool Matches(string value){return value.IndexOf(query.Text.Trim(),StringComparison.OrdinalIgnoreCase)>=0;}
        void Draw() {
            work.Children.Clear();top.Children.Clear();
            if(section==0){Board();return;}
            var matches=Db.Data.Records.Where(r=>r.Experiment==(section==2) && r.Deleted==trash &&
                Matches(r.Topic+" "+r.Title+" "+r.Details+" "+r.Metric)).OrderByDescending(r=>r.UpdatedUtc).ToList();
            var stack=Col();
            Put(work,Scroll(stack));
            if(trash)Put(top,Txt(matches.Count+" in Trash",14,Soft));
            else if(section==1)Review(matches,stack);
            else Put(top,Txt("Scores are compared within the same dataset, split, metric and goal.",13,Soft));
            if(matches.Count==0) {
                var title=trash?"Trash is empty":query.Text!=""?"No results":section==1?"Build your study deck":"Record your first experiment";
                string hint=trash?"Restore a deleted item here.":query.Text!=""?"Try a different search.":
                    section==1?"Add a question from today’s work or load the 12 practice cards.":"Log a baseline, then compare the next run using the same validation split.";
                var area=Col(Txt(title,21,White,true),Gap(Para(hint,15),0,8));
                Put(stack,Card(area,28));return;
            }
            foreach(var record in matches) {
                var r=record;
                var row=new DockPanel();
                var menu=Row();
                if(trash)Put(menu,Btn("Restore",()=>Save(r,x=>x.Deleted=false),Restore));
                else {
                    if(r.Experiment)Put(menu,IconButton("\uE8C8","Copy as new run",()=>{
                        var copy=r.Copy();copy.Id=Guid.NewGuid().ToString("N");copy.Title+=" copy";EditRecord(copy,true);
                    }));
                    Put(menu,IconButton(Edit,r.Experiment?"Edit experiment":"Edit study card",()=>EditRecord(r)));
                }
                Put(menu,IconButton(Del,trash?"Delete permanently":"Move to Trash",()=>RemoveRecord(r)));
                Docked(row,Gap(menu,13),Dock.Right);
                var text=Put(row,Col());
                string category=String.IsNullOrWhiteSpace(r.Topic)?"General":r.Topic;
                if(r.Experiment) {
                    bool best=r.Best(Db.Data.Records);
                    Put(text,Txt(category,13,Blue,true));
                    Put(text,Gap(Para(r.Title,17,White),0,5)).FontWeight=FontWeights.SemiBold;
                    Put(text,Gap(Txt(r.Metric+"   "+r.Score.ToString("G10")+"    ·    "+(r.Lower?"Lower":"Higher")+" is better"+
                        (best && !trash?"    ·    Best score":""),14,best?Mint:Soft,true),0,6));
                    if(!String.IsNullOrWhiteSpace(r.Details))Put(text,Gap(Para(r.Details,14),0,7));
                } else {
                    string next=r.NextUtc<=DateTime.UtcNow?"Due now":"Next "+r.NextUtc.ToLocalTime().ToString("MMM d, h:mm tt",CultureInfo.InvariantCulture);
                    Put(text,Txt(category+"    ·    "+next,13,Blue,true));
                    Put(text,Gap(Para(r.Title,16,White),0,6));
                }
                Put(stack,Gap(Card(row,16),0,0,11,12));
            }
        }
        void Save(StudyRecord r,Action<StudyRecord> change) {
            var copy=r.Copy();change(copy);Host.Update(d=>d.SaveRecord(copy));
        }
        void RemoveRecord(StudyRecord r) {
            var noun=r.Experiment?"experiment":"card";
            var title=r.Deleted?"Delete "+noun+" forever?":"Move "+noun+" to Trash?";
            if(!new ChoiceDialog(Host,title,r.Deleted?"This action cannot be undone.":"You can restore it from Trash.",r.Title,
                r.Deleted?"Delete permanently":"Move to Trash","Cancel",Del,true).Run(this))return;
            if(r.Deleted)Host.Update(d=>d.Records.RemoveAll(x=>x.Id==r.Id && x.Deleted));
            else Save(r,x=>x.Deleted=true);
        }
        void EditRecord(StudyRecord r,bool duplicate=false) {
            if(Form!=null){Form.Activate();return;}
            Form=new RecordEditor(Host,this,r.Copy(),duplicate);
            Form.Closed+=delegate{Form=null;};
            if(Host.Testing) {
                Form.WindowStartupLocation=WindowStartupLocation.Manual;Form.Left=-15000;Form.Top=-15000;
                Form.ShowActivated=false;Form.Show();
            } else Form.ShowDialog();
        }
        internal void CheckReviewTime() {
            if(section==1 && !trash && DateTime.UtcNow>=nextReview)Draw();
        }
        void Review(List<StudyRecord> list,StackPanel stack) {
            nextReview=list.Where(x=>x.NextUtc>DateTime.UtcNow).Select(x=>x.NextUtc).DefaultIfEmpty(DateTime.MaxValue).Min();
            var due=list.Where(x=>x.NextUtc<=DateTime.UtcNow).OrderBy(x=>x.NextUtc).ThenBy(x=>x.UpdatedUtc).ToList();
            var row=Row(Txt(due.Count+" due   ·   "+list.Count+" cards",14,Soft));
            if(!Db.Data.Records.Any(x=>x.Seed!=""))Put(row,Gap(Btn("Add 12 practice cards",()=>Host.Update(d=>StudyRecord.AddSamples(d)),Add),16));
            Put(top,row);
            if(due.Count==0)return;
            var card=due[0];
            var area=Col(Txt("Review now    ·    "+(card.Topic==""?"General":card.Topic),13,Mint,true));
            Put(area,Gap(Para(card.Title,20,White),0,10)).FontWeight=FontWeights.SemiBold;
            if(revealed==card.Id) {
                Put(area,Gap(Para(card.Details,15),0,13));
                var buttons=Put(area,Gap(Row(),0,16));
                var grades=new[]{"Again  ·  10 min","Hard  ·  6 hr","Got it  ·  "+card.Gap+(card.Gap==1?" day":" days")};
                for(int i=0;i<3;i++) {
                    int result=i;
                    Put(buttons,Gap(Btn(grades[i],()=>{revealed=null;Save(card,x=>x.Grade(result,DateTime.UtcNow));Animate();},"",i==2),0,0,10));
                }
            } else Put(area,Gap(Btn("Show answer",()=>{revealed=card.Id;Draw();Animate();},"\uE7B3",true),0,16));
            Put(stack,Gap(Rim(area,Fade("#45426982","#442B295D"),Fade("#7EC1D4FF","#4C8482D3"),22,22),0,0,11,17));
        }
        void Board() {
            var all=Db.Data.Browse(Kind.Tasks,"All","",DateTime.Today).Where(t=>!t.ReminderOnly && Matches(t.Project+" "+t.Title+" "+t.Body)).ToList();
            Put(top,Txt("Drag tasks between columns or use the arrows to move them.",13,Soft));
            var board=Put(work,new UniformGrid{Columns=3,Rows=1});
            for(int i=0;i<3;i++) {
                int lane=i;
                var items=all.Where(e=>e.Lane==lane).ToList();
                var panel=new DockPanel();
                var shell=Put(board,Gap(Card(panel,12),i==0?0:6,0,i==2?0:6));
                var original=shell.BorderBrush;
                shell.AllowDrop=true;
                shell.DragOver+=(o,e)=>{
                    e.Effects=dragged==null?DragDropEffects.None:DragDropEffects.Move;
                    if(dragged!=null)shell.BorderBrush=Paint(Mint);
                    e.Handled=true;
                };
                shell.DragLeave+=delegate{shell.BorderBrush=original;};
                shell.Drop+=(o,e)=>{
                    shell.BorderBrush=original;
                    if(dragged==null)return;
                    string id=dragged;dragged=null;
                    Host.Update(d=>d.Move(id,lane));e.Handled=true;
                };
                var label=Txt(states[i]+"    "+items.Count,15,new[]{Soft,Blue,Mint}[i],true);
                Docked(panel,Gap(label,6,5,0,14),Dock.Top);
                var cards=Col();Put(panel,Scroll(cards));
                if(items.Count==0)Put(cards,Gap(Para(i==0?"Add a task to plan your work.":i==1?"Start a task to bring it here.":"Finished tasks appear here.",14,Dim),6,8,8));
                foreach(var task in items)Put(cards,Gap(TaskCard(task),0,0,4,11));
            }
        }
        Border TaskCard(Entry task) {
            var panel=Col();
            var drag=Put(panel,new StackPanel{Cursor=Cursors.SizeAll,Background=Brushes.Transparent});
            string tag=String.IsNullOrWhiteSpace(task.Project)?"General":task.Project;
            Put(drag,Txt(tag,13,Lilac,true));
            var title=Put(drag,Gap(Para(task.Title,16,White),0,6));title.FontWeight=FontWeights.SemiBold;
            if(task.IsDone)title.TextDecorations=TextDecorations.Strikethrough;
            Put(drag,Gap(Txt(When(task)+(task.Priority==2?"   ·   High priority":""),12,Soft),0,7));
            Point? start=null;
            drag.MouseLeftButtonDown+=(o,e)=>{start=e.GetPosition(drag);};
            drag.MouseLeftButtonUp+=delegate {start=null;};
            drag.MouseMove+=(o,e)=>{
                if(e.LeftButton!=MouseButtonState.Pressed){start=null;return;}
                if(!start.HasValue || (e.GetPosition(drag)-start.Value).Length<6)return;
                start=null;dragged=task.Id;
                try {DragDrop.DoDragDrop(drag,new DataObject("ProBoo.Task",task.Id),DragDropEffects.Move);}
                finally { dragged=null; }
            };
            var tools=Put(panel,Gap(new DockPanel(),0,10));
            Docked(tools,IconButton(Edit,"Edit task",()=>Host.EditItem(Kind.Tasks,task.Id,false,null,this)),Dock.Right);
            if(task.Lane<2)Docked(tools,IconButton("\uE72A","Move to "+states[task.Lane+1],()=>Host.Update(d=>d.Move(task.Id,task.Lane+1)),Mint),Dock.Right);
            if(task.Lane>0)Docked(tools,IconButton("\uE72B","Move to "+states[task.Lane-1],()=>Host.Update(d=>d.Move(task.Id,task.Lane-1))),Dock.Right);
            if(!task.IsDone && Db.Data.Focus==null) {
                var startTask=Put(tools,Btn("Focus",()=>Host.BeginFocus(task,minutes,false),"\uE768"));
                startTask.Padding=Pad(10,6);
            }
            return Rim(panel,Fade("#82223753","#6A122441"),Paint("#38436B8D"),16,14);
        }
    }
    internal sealed class RecordEditor:Glass {
        bool dirty,saved,asking;
        internal RecordEditor(Controller host,Window owner,StudyRecord edit,bool copy):base(host) {
            Owner=owner;ShowInTaskbar=false;WindowStartupLocation=WindowStartupLocation.CenterOwner;
            bool experiment=edit.Experiment;
            bool existing=Db.Data.Records.Any(x=>x.Id==edit.Id);
            Title=experiment?(existing?"Edit experiment":"Log experiment"):(existing?"Edit study card":"New study card");
            Width=Math.Min(605,SystemParameters.WorkArea.Width-30);
            Height=Math.Min(experiment?680:560,SystemParameters.WorkArea.Height-24);
            MinWidth=480;MinHeight=400;
            var root=Ocean();Content=root;
            var form=Put(root,new DockPanel{Margin=new Thickness(24,20,24,23)});
            var header=Docked(form,Gap(new DockPanel(),0,0,0,20),Dock.Top);
            Docked(header,IconButton(CloseIcon,"Close",Close),Dock.Right);
            Drag(this,Put(header,Txt(Title,23,White,true)));
            var status=Txt("",13,Red);
            var bottom=Docked(form,Gap(new DockPanel(),0,18),Dock.Bottom);
            var area=Col();
            var title=Input(experiment?"Model or run name":"Question",edit.Title);title.MaxLength=240;
            var topic=Input(experiment?"Dataset and validation split":"Topic (optional)",edit.Topic);topic.MaxLength=125;
            var body=Input(experiment?"Parameters, observations and next step":"Answer",edit.Details,true);
            body.Height=experiment?120:155;
            var score=Input("Score",existing&&!copy?edit.Score.ToString("R",CultureInfo.CurrentCulture):"");
            var metric=Input("Metric",edit.Metric);metric.MaxLength=70;
            Action<string,TextBox> line=(caption,box)=>{
                Put(area,Gap(Txt(caption,13,Soft,true),0,0,0,7));
                Put(area,Gap(box,0,0,0,15));
                box.TextChanged+=delegate {dirty=true;status.Text="";};
            };
            line(experiment?"Run":"Prompt",title);
            line(experiment?"Comparison group":"Topic",topic);
            if(experiment) {
                line("Metric name",metric);
                var controls=Put(area,Gap(new DockPanel(),0,0,0,15));
                Button goal=null;
                goal=Btn(edit.Lower?"Lower is better":"Higher is better",()=>{
                    edit.Lower=!edit.Lower;dirty=true;goal.Content=edit.Lower?"Lower is better":"Higher is better";
                });
                Docked(controls,Gap(goal,12),Dock.Right);
                Put(controls,score);score.TextChanged+=delegate {dirty=true;status.Text="";};
            }
            line(experiment?"Run notes":"Explanation",body);
            Action save=()=>{
                if(String.IsNullOrWhiteSpace(title.Text)) {status.Text=experiment?"Name your run.":"Write a question.";title.Focus();return;}
                if(experiment) {
                    if(String.IsNullOrWhiteSpace(topic.Text) || String.IsNullOrWhiteSpace(metric.Text)){status.Text="Enter the dataset and metric.";return;}
                    double n;
                    if(!(Double.TryParse(score.Text,NumberStyles.Float,CultureInfo.CurrentCulture,out n) ||
                        Double.TryParse(score.Text,NumberStyles.Float,CultureInfo.InvariantCulture,out n)) || Double.IsInfinity(n) || Double.IsNaN(n)) {
                        status.Text="Enter a numeric score.";score.Focus();return;
                    }
                    edit.Score=n;edit.Metric=metric.Text.Trim();
                } else if(String.IsNullOrWhiteSpace(body.Text)) {status.Text="Write the answer.";body.Focus();return;}
                else if(edit.Title!=title.Text.Trim() || edit.Details!=body.Text) {edit.NextUtc=DateTime.MinValue;edit.Level=0;}
                edit.Title=title.Text.Trim();edit.Topic=topic.Text.Trim();edit.Details=body.Text;
                if(Host.Try(()=>Db.Change(d=>d.SaveRecord(edit)))) {saved=true;Close();}
            };
            Docked(bottom,Btn("Save",save,Check,true),Dock.Right);
            Docked(bottom,Gap(Btn("Cancel",Close),0,0,10),Dock.Right);
            Put(bottom,status);Put(form,Scroll(area));
            PreviewKeyDown+=(o,e)=>{
                if(e.Key==Key.Escape){e.Handled=true;Close();}
                if(e.Key==Key.S && Keyboard.Modifiers==ModifierKeys.Control){e.Handled=true;save();}
            };
            Loaded+=delegate {title.Focus();};
            Closing+=(o,e)=>{
                if(!dirty || saved || Host.Quitting)return;
                e.Cancel=true;
                if(asking)return;
                asking=true;
                Dispatcher.BeginInvoke(new Action(()=>{
                    if(!IsVisible)return;
                    bool discard=new ChoiceDialog(Host,"Discard changes?","Your edits haven’t been saved.",title.Text,
                        "Discard changes","Keep editing","\uE7BA",true).Run(this);
                    asking=false;
                    if(discard){dirty=false;Close();}
                }));
            };
        }
    }
}
