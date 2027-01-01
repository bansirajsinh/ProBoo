using System;
using System.Collections.Generic;
using System.Linq;
using System.Windows;
using System.Windows.Automation;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Effects;
using System.Windows.Media.Imaging;
using System.Windows.Shapes;
using System.Windows.Shell;

namespace ProBoo {
    public abstract class Glass : Window {
        protected const string White="#F3F7FF", Soft="#B2C2D9", Dim="#95A8C6", Mint="#80F2D6", Blue="#90CFFF", Lilac="#C5B2FF", Red="#FFAFB8", Clear="#00FFFFFF";
        protected const string Add="\uE710", Edit="\uE70F", Del="\uE74D", CloseIcon="\uE711", PinIcon="\uE718", Pinned="\uE840",
            Check="\uE73E", StarIcon="\uE734", StarOn="\uE735", DateIcon="\uE787", Widgets="\uE7F4", Gear="\uE713", Alarm="\uEA8F", Restore="\uE7A7", Clock="\uE917";
        public static string Glyph(Kind k) { return k==Kind.Motivation ? "\uE8BD" : k==Kind.Notes ? "\uE70B" : k==Kind.Tasks ? "\uE73A" : "\uE895"; }
        public static string Noun(Kind k) { return k==Kind.Notes?"note":k==Kind.Tasks?"task":"habit"; }
        public static string Ink(Kind k) { return k==Kind.Notes ? Lilac : k==Kind.Tasks ? Blue : Mint; }
        protected readonly Controller Host;
        protected Store Db { get { return Host.Db; } }
        protected static Color C(string s) { return (Color)ColorConverter.ConvertFromString(s); }
        protected static Brush Paint(string s) { var b = new SolidColorBrush(C(s)); b.Freeze(); return b; }
        protected static Brush Fade(string first,string last, double angle=60) {
            var b=new LinearGradientBrush(C(first),C(last),angle); b.Freeze(); return b;
        }
        protected static Thickness Pad(double h,double v) { return new Thickness(h,v,h,v); }
        protected static T Gap<T>(T t,double left=0,double top=0,double right=0,double bottom=0) where T:FrameworkElement {
            t.Margin=new Thickness(left,top,right,bottom);return t;
        }
        protected static T Put<T>(Panel p, T element) where T:UIElement { p.Children.Add(element);return element; }
        protected static T Docked<T>(DockPanel d, T element, Dock dock) where T:UIElement {
            DockPanel.SetDock(element,dock); return Put(d,element);
        }
        protected static StackPanel Row(params UIElement[] items) {
            var p = new StackPanel {Orientation=Orientation.Horizontal,VerticalAlignment=VerticalAlignment.Center};
            foreach(var i in items) Put(p,i); return p;
        }
        protected static StackPanel Col(params UIElement[] items) {
            var p = new StackPanel();foreach(var i in items) Put(p,i);return p;
        }
        protected static TextBlock Txt(string text,double size=14,string color=White,bool bold=false) {
            return new TextBlock { Text=text, FontSize=size,Foreground=Paint(color),FontWeight=bold?FontWeights.SemiBold:FontWeights.Normal,
                TextTrimming=TextTrimming.CharacterEllipsis, VerticalAlignment=VerticalAlignment.Center};
        }
        protected static TextBlock Para(string text, double size=14,string color=Soft) {
            var t=Txt(text,size,color);t.TextWrapping=TextWrapping.Wrap;t.LineHeight=size*1.48;return t;
        }
        protected static TextBlock Ico(string glyph,double size=18,string color=White) {
            var t=Txt(glyph,size,color); t.FontFamily=new FontFamily("Segoe Fluent Icons, Segoe MDL2 Assets");return t;
        }
        protected static Border Rim(UIElement child, Brush fill, Brush edge, double round, double pad=0) {
            return new Border { Child=child,Background=fill,BorderBrush=edge,BorderThickness=new Thickness(1),
                CornerRadius=new CornerRadius(round),Padding=new Thickness(pad) };
        }
        protected static Border Card(UIElement child, double pad=18) {
            return Rim(child,Fade("#29486592","#26162343"),Fade("#55D3E6FF","#1C8ABEFF"),21,pad);
        }
        protected static Border Chip(string word,string color) {
            var b=Rim(Txt(word,12,color,true),Paint("#0AFFFFFF"),Paint("#1CFFFFFF"),10);b.Padding=Pad(10,4);return b;
        }
        protected static Button Btn(string label, Action click, string glyph="", bool primary=false, string tip=null) {
            string ink=primary?"#08263B":White;
            var b=new Button { Content=glyph==""?(object)label:Row(Ico(glyph,16,ink),Gap(Txt(label,14,ink,true),8)),
                HorizontalAlignment=HorizontalAlignment.Left, VerticalAlignment=VerticalAlignment.Center };
            if(primary) {
                b.Background=Fade("#94FBDC","#76CBFF",25);b.Foreground=Paint(ink);b.BorderBrush=Paint("#54FFFFFF");
                b.Padding=Pad(18,11);
            }
            if(tip!=null) b.ToolTip=tip;
            AutomationProperties.SetName(b,label);
            Motion.Press(b);
            b.Click+=delegate { click(); };return b;
        }
        protected static Button IconButton(string glyph,string tip,Action click,string color=Soft,double size=34,double font=16) {
            var b=Btn(tip,click); b.Content=Ico(glyph,font,color); b.Background=Paint(Clear);
            b.BorderBrush=Paint(Clear);b.ToolTip=tip;b.Padding=new Thickness(0); b.Width=b.Height=size;
            return b;
        }
        protected static Button Tab(string caption,bool selected,Action click) {
            var b=Btn(caption,click);
            b.Padding=Pad(14,8);
            b.Foreground=Paint(selected?Mint:Soft);
            b.Background=selected?Fade("#294DF7CC","#1B50C9E7"):Paint(Clear);
            b.BorderBrush=Paint(selected?"#486AEFDA":Clear);return b;
        }
        protected static TextBox Input(string hint,string value="",bool longText=false) {
            var t=new TextBox { Text=value, Tag=hint, AcceptsReturn=longText,TextWrapping=longText?TextWrapping.Wrap:TextWrapping.NoWrap,
                VerticalContentAlignment=longText?VerticalAlignment.Top:VerticalAlignment.Center,
                VerticalScrollBarVisibility=longText?ScrollBarVisibility.Auto:ScrollBarVisibility.Hidden,
                HorizontalScrollBarVisibility=ScrollBarVisibility.Hidden,IsUndoEnabled=true };
            var menu=new ContextMenu();
            Action<string,RoutedUICommand,string> add=(name,command,keys)=>{
                var item=new MenuItem{Header=name,InputGestureText=keys};
                // Query the clipboard only after an explicit Paste command.
                item.Click+=delegate {
                    try {if(command.CanExecute(null,t))command.Execute(null,t);}
                    catch(UnauthorizedAccessException){ ClipboardWarning(t); }
                    catch(System.Runtime.InteropServices.ExternalException){ ClipboardWarning(t); }
                };
                menu.Items.Add(item);
            };
            add("Undo",ApplicationCommands.Undo,"Ctrl+Z");
            add("Redo",ApplicationCommands.Redo,"Ctrl+Y");
            add("Cut",ApplicationCommands.Cut,"Ctrl+X");
            add("Copy",ApplicationCommands.Copy,"Ctrl+C");
            add("Paste",ApplicationCommands.Paste,"Ctrl+V");
            add("Select all",ApplicationCommands.SelectAll,"Ctrl+A");
            t.ContextMenu=menu;
            AutomationProperties.SetName(t,hint);return t;
        }
        static void ClipboardWarning(TextBox field) {
            var panel=Window.GetWindow(field) as Glass;
            if(panel!=null)new ChoiceDialog(panel.Host,"Clipboard unavailable","Try the command again after the clipboard becomes available.",null,
                "Close",null,"\uE77F",false).Run(panel);
        }
        protected static ScrollViewer Scroll(UIElement child) {
            return new ScrollViewer {Content=child,HorizontalScrollBarVisibility=ScrollBarVisibility.Disabled, VerticalScrollBarVisibility=ScrollBarVisibility.Auto,
                CanContentScroll=false,PanningMode=PanningMode.VerticalOnly,Focusable=false};
        }
        protected static Button Tick(bool done,Action click,string label,bool plain=false) {
            var icon=IconButton(done?Check:"",label,click,plain?White:"#092739",30,14);
            var ring=Rim(done?Ico(Check,14,plain?White:"#052534"):null,Paint(done&&!plain?Mint:Clear),Paint(plain?White:done?Mint:"#A8BBD7"),13);
            ring.Width=ring.Height=24;
            if(done) ((TextBlock)ring.Child).HorizontalAlignment=HorizontalAlignment.Center;
            icon.Content=ring;return icon;
        }
        protected static void Shadow(UIElement e) { e.Effect=new DropShadowEffect { BlurRadius=5,ShadowDepth=1,Direction=270,Color=Colors.Black,Opacity=.96 }; }
        protected static void PickColor(Button b,bool active) {
            b.Background=Paint(active?"#2976F8D3":"#0AFFFFFF");b.BorderBrush=Paint(active?"#797DF2DE":"#28FFFFFF");b.Foreground=Paint(active?Mint:Soft);
        }
        protected static void Drag(Window w, UIElement surface) {
            surface.MouseLeftButtonDown+=delegate(object sender,MouseButtonEventArgs a) {
                if(a.ChangedButton==MouseButton.Left && a.ButtonState==MouseButtonState.Pressed) {
                    if(a.ClickCount==2 && w.ResizeMode==ResizeMode.CanResize)
                        w.WindowState=w.WindowState==WindowState.Maximized?WindowState.Normal:WindowState.Maximized;
                    else w.DragMove();
                }
            };
        }
        protected Glass(Controller host,bool widget=false) {
            Host=host; Title="ProBoo";FontFamily=new FontFamily("Segoe UI Variable Text, Segoe UI");
            Foreground=Paint(White);FontSize=14;UseLayoutRounding=true;SnapsToDevicePixels=true;
            TextOptions.SetTextFormattingMode(this,TextFormattingMode.Display);
            WindowStartupLocation=WindowStartupLocation.CenterScreen;
            WindowStyle=WindowStyle.None;Background=Paint("#091225");
            if(!widget) {
                if(!host.Testing)Loaded+=delegate { Motion.Enter(Content as UIElement,7,170); };
                WindowChrome.SetWindowChrome(this,new WindowChrome { CaptionHeight=0,ResizeBorderThickness=new Thickness(6),
                    UseAeroCaptionButtons=false,GlassFrameThickness=new Thickness(0),CornerRadius=new CornerRadius(14) });
            }
        }
        protected static Grid Ocean() {
            var p=new Grid {ClipToBounds=true, Background=new LinearGradientBrush(new GradientStopCollection {
                new GradientStop(C("#101C39"),0),new GradientStop(C("#090F23"),.50),new GradientStop(C("#15132E"),1)
            },new Point(0,0),new Point(1,1))};
            Put(p,new Border {IsHitTestVisible=false,Background=new RadialGradientBrush(C("#452E80D3"),C("#00234784")) {
                Center=new Point(.9,.19),GradientOrigin=new Point(.9,.19),RadiusX=.49,RadiusY=.67}});
            Put(p,new Border {IsHitTestVisible=false,Background=new RadialGradientBrush(C("#353CBEBC"),C("#000D2D42")) {
                Center=new Point(.18,.92),GradientOrigin=new Point(.18,.92),RadiusX=.48,RadiusY=.54}});
            Put(p,Droplet(402,-162,-110,true));
            Put(p,Droplet(276,-90,-93,false));
            return p;
        }
        protected static Ellipse Droplet(double size,double side,double top,bool right) {
            var fill=new RadialGradientBrush {Center=new Point(.5,.50),GradientOrigin=new Point(.43,.44),RadiusX=.50,RadiusY=.50};
            fill.GradientStops.Add(new GradientStop(C("#031B379A"),0));
            fill.GradientStops.Add(new GradientStop(C("#143D45BC"),.76));
            fill.GradientStops.Add(new GradientStop(C("#353D7CD4"),.95));
            fill.GradientStops.Add(new GradientStop(C("#587DC7ED"),1));
            return new Ellipse {Width=size, Height=size, Fill=fill,Stroke=Fade("#AADEF8FF","#1156CAFF"),StrokeThickness=1.3,
                IsHitTestVisible=false, HorizontalAlignment=right?HorizontalAlignment.Right:HorizontalAlignment.Left,
                VerticalAlignment=right?VerticalAlignment.Top:VerticalAlignment.Bottom,
                Margin=right?new Thickness(0,top,side,0):new Thickness(side,0,0,top)};
        }
        protected static string Day(DateTime d) {
            if(d.Date==DateTime.Today) return "Today";
            if(d.Date==DateTime.Today.AddDays(1))return "Tomorrow";
            if(d.Date==DateTime.Today.AddDays(-1))return "Yesterday";
            return d.ToString(d.Year==DateTime.Today.Year?"ddd, MMM d":"MMM d, yyyy");
        }
        protected static string When(Entry e) {
            var time=e.HasTime?"  ·  "+e.TimeText:"";
            if(e.Kind==Kind.Habits) return e.Frequency+time;
            if(e.Daily)return "Daily"+(e.Date.Date>DateTime.Today?" from "+Day(e.Date):"")+time;
            if(e.Dated) return Day(e.Date)+time;
            return e.Kind==Kind.Notes?"Edited "+Day(e.Updated.ToLocalTime()).ToLowerInvariant():"No due date";
        }
    }
}
