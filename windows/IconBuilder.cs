using System;
using System.IO;
using System.Linq;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Xml.Linq;
// Render our repository's logo at native Windows taskbar and Explorer icon sizes.
class IconBuilder {
    [STAThread]
    public static void Main(string[] args) {
        var xml=XDocument.Load(args[0]).Root;
        XNamespace ns=xml.Name.Namespace;
        var brushes=xml.Descendants(ns+"linearGradient").ToDictionary(g=>(string)g.Attribute("id"),g=>{
            var fill=new LinearGradientBrush { MappingMode=BrushMappingMode.Absolute,
                StartPoint=new Point((double)g.Attribute("x1"),(double)g.Attribute("y1")),
                EndPoint=new Point((double)g.Attribute("x2"),(double)g.Attribute("y2")) };
            foreach(var stop in g.Elements(ns+"stop")) fill.GradientStops.Add(new GradientStop(
                (Color)ColorConverter.ConvertFromString((string)stop.Attribute("stop-color")),(double?)stop.Attribute("offset")??0));
            return fill;
        });
        int[] sizes={16,24,32,48,64,128,256};
        using(var w=new BinaryWriter(File.Create(args[1]))) {
            w.Write((short)0);w.Write((short)1);w.Write((short)sizes.Length);
            int offset=6+sizes.Length*16, i=0;
            foreach(int n in sizes) {
                var visual=new DrawingVisual();
                using(var dc=visual.RenderOpen()) {
                    dc.PushTransform(new ScaleTransform(n/72.0,n/72.0));
                    dc.PushTransform(new TranslateTransform(-18,-18));
                    dc.DrawRoundedRectangle(brushes["bg"],null,new Rect(18,18,72,72),16,16);
                    foreach(var path in xml.Elements(ns+"path")) {
                        var key=((string)path.Attribute("fill")).Substring(5).TrimEnd(')');
                        dc.DrawGeometry(brushes[key],null,Geometry.Parse((string)path.Attribute("d")));
                    }
                }
                var bitmap=new RenderTargetBitmap(n,n,96,96,PixelFormats.Pbgra32);
                bitmap.Render(visual);
                var encoder=new PngBitmapEncoder();encoder.Frames.Add(BitmapFrame.Create(bitmap));
                var buffer=new MemoryStream();encoder.Save(buffer);
                if(n==128) File.WriteAllBytes(args[2],buffer.ToArray());
                w.Seek(6+i++*16,SeekOrigin.Begin);w.Write((byte)n);w.Write((byte)n);w.Write((short)0);
                w.Write((short)1);w.Write((short)32);w.Write((int)buffer.Length);w.Write(offset);
                w.Seek(offset,SeekOrigin.Begin);w.Write(buffer.ToArray());offset+=(int)buffer.Length;
            }
        }
    }
}
