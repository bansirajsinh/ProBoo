using System;
using System.Linq;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Animation;
using System.Windows.Threading;
using System.Windows.Automation;

namespace ProBoo {
    internal static class Motion {
        internal static bool Enabled { get {return SystemParameters.ClientAreaAnimation && !SystemParameters.HighContrast;} }
        internal static DoubleAnimation Ease(double from,double to,int duration) {
            return new DoubleAnimation(from,to,TimeSpan.FromMilliseconds(duration)) {
                FillBehavior=FillBehavior.Stop,EasingFunction=new CubicEase{EasingMode=EasingMode.EaseOut}
            };
        }
        internal static void Enter(UIElement element,double distance=8,int duration=180) {
            if(!Enabled || element==null)return;
            var move=new TranslateTransform();
            element.RenderTransform=move;
            move.BeginAnimation(TranslateTransform.YProperty,Ease(distance,0,duration));
            element.BeginAnimation(UIElement.OpacityProperty,Ease(.6,1,duration));
        }
        internal static void Press(Button button) {
            button.PreviewMouseLeftButtonDown+=delegate {
                if(!Enabled)return;
                var scale=new ScaleTransform();
                button.RenderTransformOrigin=new Point(.5,.5);
                button.RenderTransform=scale;
                scale.BeginAnimation(ScaleTransform.ScaleXProperty,Ease(.95,1,165));
                scale.BeginAnimation(ScaleTransform.ScaleYProperty,Ease(.95,1,165));
            };
        }
    }
    // Only the content is animated. Hit testing, focus and window bounds remain stable.
    internal abstract class FloatingPanel:Glass {
        protected readonly StackPanel Body=Col();
        protected FloatingPanel(Controller host,double width,string title):base(host,true) {
            Title=title;ShowInTaskbar=false;WindowStartupLocation=WindowStartupLocation.CenterScreen;
            AllowsTransparency=true;Background=Brushes.Transparent;ResizeMode=ResizeMode.NoResize;
            Width=Math.Min(width,SystemParameters.WorkArea.Width-30);
            MaxHeight=SystemParameters.WorkArea.Height-20;SizeToContent=SizeToContent.Height;
            var surface=new Grid();
            Put(surface,new Border {CornerRadius=new CornerRadius(22),IsHitTestVisible=false,
                Background=new RadialGradientBrush(C("#273BACCC"),C("#003C5A8E")){
                    Center=new Point(.02,.03),GradientOrigin=new Point(.02,.03),RadiusX=.85,RadiusY=.95}});
            Put(surface,Scroll(Body));
            var edge=new LinearGradientBrush(new GradientStopCollection{
                new GradientStop(C("#BECCF6FF"),0),new GradientStop(C("#474C6E92"),.54),
                new GradientStop(C("#847A95CD"),1)},new Point(0,0),new Point(1,1));
            var panel=Rim(surface,Fade("#FC122342","#FC10152C",40),edge,23);
            var frame=new Grid();
            Put(frame,new Border{CornerRadius=new CornerRadius(23),Background=Paint("#A2040812"),
                Effect=new System.Windows.Media.Effects.DropShadowEffect{Color=Colors.Black,ShadowDepth=4,BlurRadius=17,Opacity=.7}});
            Put(frame,panel);
            Content=Gap(frame,12,12,12,14);
            PreviewKeyDown+=(s,e)=>{if(e.Key==Key.Escape){e.Handled=true;Close();}};
            if(host!=null && host.Testing) {
                WindowStartupLocation=WindowStartupLocation.Manual;Left=-15000;Top=-15000;ShowActivated=false;
            } else Loaded+=delegate {Motion.Enter(frame,5,160);};
        }
        protected FrameworkElement Header(string icon,string heading,string accent,string closeName) {
            var head=new DockPanel();
            Docked(head,IconButton(CloseIcon,closeName,Close,Soft,30,13),Dock.Right);
            var badge=Rim(Ico(icon,17,accent),Paint("#13FFFFFF"),Paint("#30FFFFFF"),13,10);
            Docked(head,Gap(badge,0,0,11),Dock.Left);
            Put(head,Txt(heading,16,White,true));
            Drag(this,head.Children[head.Children.Count-1]);
            return head;
        }
    }
    internal sealed class ChoiceDialog:FloatingPanel {
        internal bool Accepted;
        readonly Button cancel;
        internal ChoiceDialog(Controller host,string title,string detail,string subject,string proceed,
            string cancelName,string icon,bool danger):base(host,490,title) {
            Body.Margin=new Thickness(23,19,23,21);
            Put(Body,Header(icon,title,danger?Red:Mint,"Close dialog"));
            if(!String.IsNullOrWhiteSpace(subject)) {
                var text=Para(subject,16,White);text.FontWeight=FontWeights.SemiBold;text.MaxHeight=72;
                Put(Body,Gap(text,0,16));
            }
            Put(Body,Gap(Para(detail,14,Soft),0,11));
            var bar=Put(Body,Gap(new WrapPanel {HorizontalAlignment=HorizontalAlignment.Right},0,18));
            if(cancelName!=null) {
                cancel=Put(bar,Gap(Btn(cancelName,Close),0,4,10));
                cancel.MinWidth=92;
            }
            var action=Put(bar,Gap(Btn(proceed,()=>{Accepted=true;Close();}),0,4));
            action.FontWeight=FontWeights.SemiBold;action.Padding=Pad(18,10);
            action.Foreground=Paint("#091626");
            action.Background=danger?Fade("#FFB9BC","#FF8BA5",15):Fade("#8EF2D8","#8AD1FF",15);
            action.MinWidth=94;
            Loaded+=delegate { (cancel??action).Focus(); };
        }
        internal bool Run(Window owner) {
            if(owner!=null && owner.IsVisible && owner.WindowState!=WindowState.Minimized) {
                Owner=owner;
                if(Host!=null && !Host.Testing && !(owner is Sticky))WindowStartupLocation=WindowStartupLocation.CenterOwner;
            }
            Topmost=(owner!=null && owner.Topmost) || (Host!=null && Host.Windows.Values.Any(w=>w.Topmost));
            if(Host!=null && Host.Testing) {
                var driver=Host.OnDialog;
                if(driver==null)throw new InvalidOperationException("Unhandled dialog: "+Title);
                Exception failure=null;
                Loaded+=delegate {Dispatcher.BeginInvoke(new Action(()=>{
                    try{driver(this);}catch(Exception e){failure=e;}
                    finally {if(IsVisible)Close();}
                }),DispatcherPriority.ApplicationIdle);};
                ShowDialog();
                if(failure!=null)throw failure;
            } else ShowDialog();
            return Accepted;
        }
    }
    internal sealed class GlassNotice:FloatingPanel {
        readonly DispatcherTimer clock=new DispatcherTimer();
        internal string ItemId;
        internal int Minutes;
        internal DateTime Date,Occurrence;
        internal DateTime? ForDay;
        internal bool Motivational;
        internal GlassNotice(Controller host,string title,string body,string icon,string actionLabel,Action action,
            string secondaryLabel=null,Action secondary=null):base(host,407,title) {
            ShowActivated=false;Topmost=!host.Testing;
            Body.Margin=new Thickness(19,15,18,18);
            Put(Body,Header(icon,title,Mint,"Dismiss"));
            var description=Put(Body,Gap(Para(body,15,White),0,10));
            description.MaxHeight=155;
            if(action!=null) {
                var bar=Put(Body,Gap(Row(),0,15));
                Put(bar,Btn(actionLabel,()=>{Close();action();},"",true));
                if(secondary!=null)Put(bar,Gap(Btn(secondaryLabel,()=>{Close();secondary();}),9));
            }
            if(!host.Testing) {
                WindowStartupLocation=WindowStartupLocation.Manual;
                var area=SystemParameters.WorkArea;
                Left=area.Right-Width-4;Top=area.Bottom-310;
                SizeChanged+=delegate {Top=Math.Max(area.Top,area.Bottom-ActualHeight-3);};
                clock.Interval=TimeSpan.FromSeconds(action==null?6:12);
                clock.Tick+=delegate { Close(); };
                Loaded+=delegate {clock.Start();};
                MouseEnter+=delegate {clock.Stop();};MouseLeave+=delegate {clock.Start();};
                Closed+=delegate {clock.Stop();};
            }
        }
    }
    internal sealed class QuickMenu:FloatingPanel {
        bool closing;
        internal QuickMenu(Controller host):base(host,292,"ProBoo") {
            Topmost=!host.Testing;
            Body.Margin=new Thickness(11);
            Put(Body,Gap(Row(new Image{Source=host.Logo,Width=26,Height=26},Gap(Txt("ProBoo",17,White,true),10)),11,6,0,9));
            Link("Open ProBoo","\uE8A7",()=>Host.Open(null));
            foreach(Kind k in new[]{Kind.Notes,Kind.Tasks,Kind.Habits}){
                var mode=k;
                Link("New "+Noun(mode),Glyph(mode),()=>Host.EditItem(mode,null,false));
            }
            Link("New reminder",Alarm,()=>Host.NewReminder());
            Link("Learn Python & ML","\uE82D",Host.OpenLearning);
            Link("Projects & study","\uE943",Host.OpenStudio);
            Link("Bring widgets forward",Widgets,()=>{foreach(var w in Host.Windows.Values)w.Reveal();}).IsEnabled=host.Windows.Count>0;
            Link("Settings",Gear,()=>{Host.Open(null);if(Host.CurrentEditor==null)Host.Main.ShowSettings();});
            Put(Body,Gap(new Border{Background=Paint("#2DFFFFFF"),Height=1},9,7,9,7));
            Link("Exit ProBoo","\uE7E8",Host.Exit);
            if(!host.Testing) {
                WindowStartupLocation=WindowStartupLocation.Manual;
                Left=SystemParameters.WorkArea.Right-Width;Top=SystemParameters.WorkArea.Bottom-410;
                SizeChanged+=delegate {Top=SystemParameters.WorkArea.Bottom-ActualHeight;};
                Deactivated+=delegate { if(!closing)Close(); };
            }
            Closing+=delegate {closing=true;};
        }
        Button Link(string text,string icon,Action action) {
            var b=Put(Body,Btn(text,()=>{Close();Dispatcher.BeginInvoke(action);},icon));
            b.HorizontalAlignment=HorizontalAlignment.Stretch;b.HorizontalContentAlignment=HorizontalAlignment.Left;
            b.BorderBrush=b.Background=Brushes.Transparent;b.Padding=Pad(12,10);
            return b;
        }
    }
}
