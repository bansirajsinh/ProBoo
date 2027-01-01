using System;
using System.Linq;
using System.Runtime.InteropServices;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Controls.Primitives;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using Shape=System.Windows.Shapes.Path;

namespace ProBoo {
    // Independent, unowned tool windows. Never reparent a window into Explorer.
    public class Sticky:Glass {
        [DllImport("user32.dll")] static extern bool SetWindowPos(IntPtr handle,IntPtr after,int x,int y,int w,int h,uint flags);
        [DllImport("user32.dll")] static extern int GetWindowLong(IntPtr handle,int index);
        [DllImport("user32.dll")] static extern int SetWindowLong(IntPtr handle,int index,int style);
        [DllImport("user32.dll")] static extern bool IsIconic(IntPtr handle);
        [DllImport("user32.dll")] static extern bool ShowWindow(IntPtr handle,int command);
        readonly StackPanel contents=Col();
        readonly Border background;
        readonly TextBlock count=Txt("",12,White);
        readonly Button layer,shade;
        readonly string id;
        readonly Kind kind;
        readonly ScrollViewer scroll;
        bool removing;
        Entry[] displayed;
        DateTime lastDay;
        long lastSlot=long.MinValue;
        IntPtr handle;
        public Sticky(Controller host,Pin pin):base(host,true) {
            kind=pin.Kind;id=pin.Item;
            Title="ProBoo · "+kind;
            AllowsTransparency=true;Background=Brushes.Transparent;
            ShowActivated=false;ShowInTaskbar=false;ResizeMode=ResizeMode.NoResize;
            WindowStartupLocation=WindowStartupLocation.Manual;
            MinWidth=298;MinHeight=194;
            Width=Math.Max(MinWidth,Math.Min(SystemParameters.VirtualScreenWidth,pin.W));
            Height=Math.Max(MinHeight,Math.Min(SystemParameters.VirtualScreenHeight,pin.H));
            Left=host.Testing?-16000:pin.X;Top=host.Testing?-16000:pin.Y;
            var root=new Grid(); Content=root;
            var p=new DockPanel { Margin=new Thickness(16,11,16,10) };
            var edge=new LinearGradientBrush(new GradientStopCollection {
                new GradientStop(C("#D0FFFFFF"),0),new GradientStop(C("#38FFFFFF"),.37),
                new GradientStop(C("#70FFFFFF"),.75),new GradientStop(C("#B4FFFFFF"),1)
            },new Point(0,0),new Point(1,1));
            // The 1/255 alpha hit surface keeps the clear center draggable on a layered HWND.
            background=Put(root,Rim(p,Paint("#01FFFFFF"),edge,26));
            Shadow(background);
            var glint=new Shape {Data=Geometry.Parse("M 2,28 Q 2,1 30,1 L 98,1 C 48,3 11,0 2,28 M 7,17 Q 13,4 26,4 Q 14,7 7,17 Z"),
                Fill=Fade("#F2FFFFFF","#0FFFFFFF",6),IsHitTestVisible=false,
                HorizontalAlignment=HorizontalAlignment.Left,VerticalAlignment=VerticalAlignment.Top};
            Put(root,glint);
            Put(root,new Shape {Data=Geometry.Parse("M 0,27 L 42,27 Q 70,27 70,0 Q 65,23 44,25 Z"), Fill=Paint("#94FFFFFF"),
                IsHitTestVisible=false,HorizontalAlignment=HorizontalAlignment.Right,VerticalAlignment=VerticalAlignment.Bottom});
            var header=Docked(p,Gap(new DockPanel(),0,0,0,10),Dock.Top);
            Docked(header,IconButton(CloseIcon,"Remove widget and keep items",()=>Host.TogglePin(kind,id),White,29,13),Dock.Right);
            if(kind==Kind.Motivation)
                Docked(header,IconButton(Add,"Save reading as note",Host.SaveReading,White,30,17),Dock.Right);
            else Docked(header,IconButton(Add,"New "+Noun(kind),()=>Host.EditItem(kind,null,id!=""),White,30,17),Dock.Right);
            if(kind==Kind.Tasks || kind==Kind.Habits)
                Docked(header,IconButton("\uE8F1","Routine library",()=>Host.Main.ShowLibrary(kind,this),White,30,15),Dock.Right);
            var drag=Put(header,new Border { Background=Paint("#01FFFFFF"),Cursor=Cursors.SizeAll,ToolTip="Drag to move",
                Child=Row(Ico(Glyph(kind),16,White),Gap(Txt(kind==Kind.Motivation?"Daily motivation":id==""?kind.ToString():"Sticky "+Noun(kind),16,White,true),9))});
            drag.MouseLeftButtonDown+=(o,e)=> {
                if(e.ButtonState==MouseButtonState.Pressed) {DragMove();SaveBounds();}
            };
            var footer=Docked(p,Gap(new DockPanel(),0,8,13),Dock.Bottom);
            layer=Docked(footer,IconButton(PinIcon,"Keep above windows",()=>Change(v=>v.Above=!v.Above),White,29,14),Dock.Right);
            shade=Docked(footer,IconButton("\uE706","Toggle contrast for bright wallpaper",()=>Change(v=>v.Shade=!v.Shade),White,29,15),Dock.Right);
            Docked(footer,Gap(IconButton("\uE8A7","Open "+kind,()=>Host.Open(kind==Kind.Motivation?Kind.Notes:kind),White,28,14),0,0,5),Dock.Left);
            Put(footer,count);
            scroll=Scroll(contents);Put(p,scroll);
            var grip=new Thumb {Width=25,Height=25,Margin=new Thickness(0,0,5,5),Cursor=Cursors.SizeNWSE,
                HorizontalAlignment=HorizontalAlignment.Right,VerticalAlignment=VerticalAlignment.Bottom,Opacity=0.01,ToolTip="Drag to resize"};
            Put(root,grip);
            grip.DragDelta+=(o,e)=>{
                Width=Math.Min(SystemParameters.VirtualScreenWidth,Math.Max(MinWidth,Width+e.HorizontalChange));
                Height=Math.Min(SystemParameters.VirtualScreenHeight,Math.Max(MinHeight,Height+e.VerticalChange));
            };
            grip.DragCompleted+=delegate { SaveBounds(); };
            SourceInitialized+=delegate {
                handle=new WindowInteropHelper(this).Handle;
                SetWindowLong(handle,-20,GetWindowLong(handle,-20)|0x08000080); // WS_EX_NOACTIVATE | WS_EX_TOOLWINDOW
                if(!Host.Testing) KeepVisible();
            };
            Loaded+=delegate { if(!Topmost) Bottom(); };
            // A desktop widget never asks to become the foreground window.
            SystemParameters.StaticPropertyChanged+=WorkAreaChanged;
            Closed+=delegate {SystemParameters.StaticPropertyChanged-=WorkAreaChanged;};
            Closing+=(o,e)=>{
                if(!Host.Quitting && !removing) {
                    e.Cancel=true;Dispatcher.BeginInvoke(new Action(()=>Host.TogglePin(kind,id)));
                }
            };
        }
        void WorkAreaChanged(object sender,System.ComponentModel.PropertyChangedEventArgs e) {
            if(!Host.Testing && !removing && e.PropertyName=="WorkArea")Dispatcher.BeginInvoke(new Action(KeepVisible));
        }
        internal void EnsureDesktop() {
            if(handle==IntPtr.Zero || removing || !IsIconic(handle))return;
            ShowWindow(handle,4); // SW_SHOWNOACTIVATE
            if(!Topmost)Bottom();
        }
        void KeepVisible() {
            var r=new NativeRect();
            if(!GetWindowRect(handle,out r))return;
            bool visible=System.Windows.Forms.Screen.AllScreens.Any(s=>s.WorkingArea.IntersectsWith(
                new System.Drawing.Rectangle(r.Left+30,r.Top+6,Math.Max(1,r.Right-r.Left-60),32)));
            if(!visible){Left=SystemParameters.WorkArea.Left+26;Top=SystemParameters.WorkArea.Top+26;}
        }
        [StructLayout(LayoutKind.Sequential)]
        struct NativeRect {public int Left,Top,Right,Bottom;}
        [DllImport("user32.dll")] static extern bool GetWindowRect(IntPtr hwnd,out NativeRect bounds);
        void Bottom() { if(handle!=IntPtr.Zero) SetWindowPos(handle,new IntPtr(1),0,0,0,0,0x0013); }
        public void Reveal() {
            if(!IsVisible) Show();
            if(WindowState==WindowState.Minimized)WindowState=WindowState.Normal;
            if(!Topmost) SetWindowPos(handle,IntPtr.Zero,0,0,0,0,0x0013);
        }
        void Change(Action<Pin> update) {
            Host.Update(d=>{var pin=d.Find(kind,id); if(pin!=null) update(pin);});
        }
        void SaveBounds() { Change(v=>{v.X=Left;v.Y=Top;v.W=Width;v.H=Height;}); }
        public void Dismiss(){removing=true;Close();}
        public void Refresh(Pin pin) {
            if(Topmost!=pin.Above) {
                Topmost=pin.Above;
                if(!Topmost) Bottom();
            }
            layer.Content=Ico(pin.Above?Pinned:PinIcon,14);
            layer.ToolTip=pin.Above?"Keep on desktop":"Keep above windows";
            shade.ToolTip=pin.Shade?"Use transparent glass":"Add contrast for bright wallpaper";
            background.Background=Paint(pin.Shade?"#AD101013":"#01FFFFFF");
            if(kind==Kind.Motivation) {
                var now=DateTime.Now;
                if(lastSlot==Library.Slot(now))return;
                lastSlot=Library.Slot(now);contents.Children.Clear();
                var reading=Library.Current(now);
                var quote=Put(contents,Gap(Para(reading.Display,18,White),0,4));
                quote.FontWeight=FontWeights.SemiBold;
                Put(contents,Gap(Para(reading.Credit,13,White),0,12));
                count.Text=now.Hour>=8 && now.Hour<20?"Next at 8 PM":"Next at 8 AM";
                return;
            }
            var all=Db.Data.Browse(kind,"All","",DateTime.Today).Where(e=>id=="" || id==e.Id).ToList();
            // Skip visually identical content on unrelated saves, timer updates and widget moves.
            if(lastDay==DateTime.Today && displayed!=null && displayed.Length==all.Count &&
                displayed.Zip(all,(a,b)=>a.Id==b.Id && a.Updated==b.Updated && a.Star==b.Star &&
                    a.Done==b.Done && a.Checks.SequenceEqual(b.Checks)).All(match=>match))return;
            lastDay=DateTime.Today;displayed=all.ToArray();
            contents.Children.Clear();
            if(all.Count==0) {
                var b=Btn("New "+Noun(kind),()=>Host.EditItem(kind,null,false),Add);
                b.Margin=new Thickness(4,16,0,0); Put(contents,b);
            }
            foreach(var item in all) {
                var e=item;
                var block=Put(contents,Gap(new DockPanel(),0,3,0,12));
                var tools=Row(IconButton(Edit,"Edit "+Noun(kind),()=>Host.EditItem(kind,e.Id,false),White,28,14),
                    IconButton(Del,"Move to Trash",()=>Host.Remove(e,this),White,28,14));
                if(id!="") Docked(block,Gap(tools,0,0,0,7),Dock.Bottom);
                else Docked(block,Gap(tools,6),Dock.Right);
                if(kind!=Kind.Notes) {
                    bool hit=e.Complete(DateTime.Today);
                    var done=Tick(hit,()=>Host.Update(d=>d.Toggle(e.Id,DateTime.Today)),hit?"Undo completion":"Complete "+Noun(kind),true);
                    done.VerticalAlignment=VerticalAlignment.Top;
                    done.IsEnabled=kind==Kind.Tasks ? !e.Daily || e.Date.Date<=DateTime.Today : e.Scheduled(DateTime.Today) || hit;
                    Docked(block,Gap(done,0,0,7),Dock.Left);
                }
                var text=Put(block,new StackPanel{Cursor=Cursors.Hand,Background=Paint("#01FFFFFF")});
                text.MouseLeftButtonUp+=(s,a)=>{a.Handled=true;Host.EditItem(kind,e.Id,false);};
                if(!String.IsNullOrWhiteSpace(e.Title) || id=="") {
                    var name=Put(text,Gap(Txt((e.Star?"★  ":"")+e.Name,id==""?15:20,White,true),0,4));
                    if(kind==Kind.Tasks && e.IsDone)name.TextDecorations=TextDecorations.Strikethrough;
                    if(id!="") name.TextWrapping=TextWrapping.Wrap;
                }
                if(!String.IsNullOrWhiteSpace(e.Body) && (id!="" || (kind==Kind.Notes && !String.IsNullOrWhiteSpace(e.Title)))) {
                    var preview=Put(text,Gap(Para(e.Body,id==""?13:16,White),0,6));
                    if(id=="")preview.MaxHeight=39;
                }
                if(kind!=Kind.Notes || e.Dated) Put(text,Gap(Txt(When(e),12,White),0,6));
            }
            count.Text=id!=""?(kind==Kind.Habits?all.First().Streak(DateTime.Today)+" day streak":"Open "+kind):
                kind==Kind.Notes?all.Count+(all.Count==1?" note":" notes"):
                kind==Kind.Tasks?all.Count(e=>!e.IsDone)+" open":
                all.Count(e=>e.Checked(DateTime.Today) && e.Scheduled(DateTime.Today))+" of "+all.Count(e=>e.Scheduled(DateTime.Today))+" today";
        }
    }
}
