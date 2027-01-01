using System;
using System.Collections.Generic;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Windows.Media.Imaging;
using System.Xml;
using System.Xml.Linq;

namespace ProBoo {
    internal sealed class Lesson {
        internal string Id,Number,Group,Title,Body,Code,Output,Tip,Question,Answer,Exercise;
        internal XElement Source;
        internal Lesson Lab;
        internal int First,Last;
    }

    // Only the original labs are assembly resources. A personal book stays in local app data.
    internal sealed class Courses {
        internal readonly List<Lesson> Python=new List<Lesson>(), ML=new List<Lesson>();
        internal string Warning;
        readonly string path;
        static string[] Lines(string key) {
            using(var stream=typeof(Courses).Assembly.GetManifestResourceStream(key))
            using(var reader=new StreamReader(stream))
                return reader.ReadToEnd().Replace("\r","").Split(new[]{'\n'},StringSplitOptions.RemoveEmptyEntries);
        }
        internal Courses(string file) {
            path=file;
            var results=Lines("Outputs.txt");
            string group="",track="";
            int count=0,chapter=0,i=0;
            foreach(var line in Lines("Course.txt")) {
                string[] cells=line.Split('|');
                if(line.StartsWith("@")) {
                    if(track!=cells[0])chapter=0;
                    track=cells[0];group=cells[1];chapter++;count=0;continue;
                }
                bool ml=track=="@ML";
                string n=chapter+"."+(++count);
                (ml?ML:Python).Add(new Lesson{Id=(ml?"ml-":"lab-")+n,Number=n,Group=group,Title=cells[0],
                    Body=cells[1],Code=cells[2].Replace("~","\n"),Tip=cells[3],Question=cells[4],Answer=cells[5],
                    Exercise=cells[6],Output=results[i++].Replace("~","\n")});
            }
            if(!File.Exists(path))return;
            try {
                var topics=new List<Lesson>();
                using(var pack=new ZipArchive(File.OpenRead(path)))
                using(var source=pack.GetEntry("lessons.xml").Open())
                using(var reader=XmlReader.Create(source,new XmlReaderSettings{XmlResolver=null,
                    DtdProcessing=DtdProcessing.Prohibit,MaxCharactersInDocument=5000000})) {
                    foreach(var node in XElement.Load(reader).Elements("lesson")) {
                        string n=(string)node.Attribute("n");
                        string title=(string)node.Attribute("title");
                        var lab=Python[int.Parse(n.Split('.')[0])-1];
                        var lines=node.Elements("p").Select(p=>p.Value.Trim()).ToList();
                        string intro=lines.FirstOrDefault(p=>p.Length>20)??String.Join(" ",lines);
                        if(intro.Length>370)intro=intro.Substring(0,367)+"…";
                        var question=title.EndsWith("?")?title:"What is the key idea behind "+title+"?";
                        if(intro.Contains("   ·   ")) {
                            var rows=lines.Where(p=>p.Contains("   ·   ")).Take(4).ToList();
                            intro=String.Join("\n",rows);
                            question="Can you give two examples or distinctions from the table on "+title+"?";
                        } else if(n=="17.3.3") {
                            question="Which methods does a class implement to work in a with statement?";
                            intro="__enter__ sets up the resource and returns the value bound by as. __exit__ receives exception information and performs cleanup.";
                        } else if(n=="9.3.9") {
                            question="How can a dictionary track counts by category in one pass?";
                            intro="Use each category as a key and update counts[key] = counts.get(key, 0) + 1. The default handles a category on its first occurrence.";
                        } else if(n=="16.2.7") {
                            question="When do the else and finally blocks of a try statement run?";
                            intro="The else block runs when the try body finishes normally. The finally block handles cleanup even if an exception propagates.";
                        } else if(intro.Length>38 && title.Length>3 && intro.IndexOf(title,StringComparison.OrdinalIgnoreCase)>=0) {
                            int offset=intro.IndexOf(title,StringComparison.OrdinalIgnoreCase);
                            question="Fill the gap. "+intro.Remove(offset,title.Length).Insert(offset,"_____");
                            if(question.Length>230)question="What does "+title+" mean in Python?";
                        }
                        var entry=new Lesson {Id="py-"+n,Number=n,Group=(string)node.Attribute("group"),Title=title,
                            Source=node,First=(int)node.Attribute("start"),Last=(int)node.Attribute("end"),Lab=lab,
                            Question=question,
                            Answer=intro, Exercise="Write a short example for "+title+". Predict the result, run it in your editor and explain what changes when you vary one input."};
                        if(entry.First<11 || entry.Last>365 || entry.Last<entry.First || string.IsNullOrWhiteSpace(entry.Group)
                            || string.IsNullOrWhiteSpace(title) || pack.GetEntry("pages/"+entry.First+".jpg")==null)
                            throw new InvalidDataException();
                        topics.Add(entry);
                    }
                }
                if(topics.Count!=371 || topics.Select(t=>t.Id).Distinct().Count()!=371 ||
                    topics.Select(t=>t.Group).Distinct().Count()!=18)throw new InvalidDataException();
                Python=topics;
            } catch(Exception) {
                Warning="The personal Python book could not be read. The built-in Python labs are still available. Rebuild python.proboo to restore the full index.";
            }
        }
        internal BitmapImage Image(string name) {
            try {
                using(var pack=new ZipArchive(File.OpenRead(path))) {
                    var entry=pack.GetEntry(name);
                    if(entry==null || entry.Length>16000000)return null;
                    using(var raw=entry.Open())
                    using(var stream=new MemoryStream((int)entry.Length)) {
                        raw.CopyTo(stream);stream.Position=0;
                        var picture=new BitmapImage();
                        picture.BeginInit();picture.CacheOption=BitmapCacheOption.OnLoad;
                        picture.StreamSource=stream;
                        picture.EndInit();picture.Freeze();
                        return picture;
                    }
                }
            } catch(Exception) {return null;}
        }
    }
}
