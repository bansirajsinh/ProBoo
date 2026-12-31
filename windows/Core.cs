using System;
using System.Collections.Generic;
using System.IO;
using System.Globalization;
using System.Linq;
using System.Xml;
using System.Xml.Serialization;
using System.Text;

namespace ProBoo {
    public enum Kind { Notes, Tasks, Habits, Motivation }
    public class Entry {
        public string Id = Guid.NewGuid().ToString("N");
        public Kind Kind;
        public string Title = "", Body = "";
        public DateTime Updated = DateTime.UtcNow, Date = DateTime.Today;
        public bool Deleted, Star, Done, Dated, HasTime, Remind;
        public int Minutes = 540, Days = 127, Priority = 1;
        public List<string> Checks = new List<string>();
        public string Early = "", Alert = "";

        public Entry Copy() {
            var copy = (Entry)MemberwiseClone();
            copy.Checks = new List<string>(Checks);
            return copy;
        }
        public static string Key(DateTime d) { return d.ToString("yyyy-MM-dd", CultureInfo.InvariantCulture); }
        public string Name {
            get {
                if (!String.IsNullOrWhiteSpace(Title)) return Title.Trim();
                var first = Body.Trim().Split(new[]{'\r','\n'}, 2)[0];
                return first.Length > 85 ? first.Substring(0, Char.IsHighSurrogate(first[83]) ? 83 : 84).TrimEnd() + "…" : first;
            }
        }
        public bool Scheduled(DateTime day) {
            return Kind == Kind.Habits && day.Date >= Date.Date && (Days & (1 << (int)day.DayOfWeek)) != 0;
        }
        public bool Checked(DateTime day) { return Checks.Contains(Key(day)); }
        public bool Complete(DateTime today) { return Kind == Kind.Habits ? Checked(today) : Done; }
        public int Streak(DateTime day) {
            if (Kind != Kind.Habits || Days == 0 || day.Date < Date.Date) return 0;
            int count = 0;
            for (var d = day.Date; d >= Date.Date; d = d.AddDays(-1)) {
                if (Scheduled(d)) {
                    if (Checked(d)) count++;
                    else if (d != day.Date) break;
                }
                if (d == DateTime.MinValue.Date) break;
            }
            return count;
        }
        public DateTime Due { get { return Date.Date.AddMinutes(HasTime ? Minutes : 1439); } }
        public string TimeText { get { return DateTime.Today.AddMinutes(Minutes).ToString("h:mm tt",CultureInfo.InvariantCulture); } }
        public string Frequency {
            get {
                if (Days == 127) return "Every day";
                if (Days == 62) return "Weekdays";
                if (Days == 65) return "Weekends";
                return String.Join(" · ", Enumerable.Range(1,7).Where(i=>(Days & 1<<(i%7))!=0)
                    .Select(i=>CultureInfo.CurrentCulture.DateTimeFormat.GetAbbreviatedDayName((DayOfWeek)(i%7))));
            }
        }
        public bool Valid() {
            return !String.IsNullOrWhiteSpace(Id) && Title != null && Body != null &&
                Kind!=Kind.Motivation && Enum.IsDefined(typeof(Kind), Kind) && (!String.IsNullOrWhiteSpace(Title) ||
                (Kind == Kind.Notes && !String.IsNullOrWhiteSpace(Body))) && Days>0 && Days<128 &&
                Minutes>=0 && Minutes<1440 && Priority>=0 && Priority<=2 && Checks!=null;
        }
    }
    public class Pin {
        public Kind Kind;
        public string Item = "";
        public double X, Y, W = 352, H = 364;
        public bool Above, Shade;
        public string Key { get { return Kind.ToString()+"/"+Item; } }
        public Pin Copy() { return (Pin) MemberwiseClone(); }
    }
    public class Collection {
        public int Format = 1;
        public bool DailyAlerts=true;
        public long LastReading=long.MinValue;
        public List<Entry> Entries = new List<Entry>();
        public List<Pin> Pins = new List<Pin>();
        public Collection Copy() {
            return new Collection { DailyAlerts=DailyAlerts, LastReading=LastReading, Entries = Entries.Select(e=>e.Copy()).ToList(), Pins = Pins.Select(p=>p.Copy()).ToList() };
        }
        public Entry Get(string id) { return Entries.FirstOrDefault(e=>e.Id == id); }
        public Pin Find(Kind k, string id) { return Pins.FirstOrDefault(p=>p.Kind==k && p.Item==id); }
        public void Save(Entry e) {
            if (!e.Valid()) throw new InvalidDataException("Please enter a title or note text and a valid schedule.");
            Entry old=Get(e.Id);
            if (old!=null && (old.Kind!=e.Kind || old.Deleted)) throw new InvalidOperationException("This item has moved to Trash.");
            var item=e.Copy();
            item.Updated=DateTime.UtcNow;
            if (old==null) Entries.Add(item);
            else {
                item.Done=old.Done;
                item.Checks=new List<string>(old.Checks);
                if (old.Date==item.Date && old.Minutes==item.Minutes && old.HasTime==item.HasTime) {
                    item.Early=old.Early; item.Alert=old.Alert;
                } else { item.Early=item.Alert=""; }
                Entries[Entries.IndexOf(old)] = item;
            }
        }
        public void Toggle(string id, DateTime date) {
            var e=Get(id);
            if (e==null || e.Deleted) return;
            if (e.Kind==Kind.Tasks) e.Done=!e.Done;
            else if (e.Kind==Kind.Habits && date.Date<=DateTime.Today) {
                var key=Entry.Key(date);
                if (!e.Checks.Remove(key) && e.Scheduled(date)) e.Checks.Add(key);
            } else return;
            e.Updated=DateTime.UtcNow;
        }
        public void Trash(string id) {
            var e=Get(id);
            if (e==null) return;
            Pins.RemoveAll(p=>p.Item==id);
            e.Deleted=true;
        }
        public void Restore(string id) { var e=Get(id); if(e!=null) e.Deleted=false; }
        public void Purge(string id) { Entries.RemoveAll(e=>e.Id==id && e.Deleted); }
        public IEnumerable<Entry> Browse(Kind k, string filter, string search, DateTime today) {
            search=(search??"").Trim();
            var q=Entries.Where(e=>e.Kind==k && e.Deleted==(filter=="Trash") &&
                (e.Title.IndexOf(search,StringComparison.OrdinalIgnoreCase)>=0 ||
                 e.Body.IndexOf(search,StringComparison.OrdinalIgnoreCase)>=0));
            switch(filter) {
                case "Starred": q=q.Where(e=>e.Star); break;
                case "Dated": q=q.Where(e=>e.Dated); break;
                case "Open": q=q.Where(e=>!e.Done); break;
                case "Completed": q=q.Where(e=>e.Done); break;
                case "Today": q=q.Where(e=>k==Kind.Habits ? e.Scheduled(today) : e.Dated && e.Date.Date==today.Date); break;
            }
            if(k==Kind.Tasks) return q.OrderBy(e=>e.Done).ThenBy(e=>e.Dated?e.Due:DateTime.MaxValue)
                .ThenByDescending(e=>e.Priority).ThenByDescending(e=>e.Updated);
            if(k==Kind.Habits) return q.OrderByDescending(e=>e.Scheduled(today)).ThenBy(e=>e.HasTime?e.Minutes:1440).ThenBy(e=>e.Name);
            return q.OrderByDescending(e=>e.Star).ThenByDescending(e=>filter=="Dated"?e.Date.Date:e.Updated);
        }
        public bool Valid() {
            return Format==1 && Entries!=null && Pins!=null && Entries.All(e=>e!=null && e.Valid()) &&
                Entries.Select(e=>e.Id).Distinct().Count()==Entries.Count && Pins.All(p=>p!=null && p.Item!=null &&
                Math.Abs(p.X)<1000000 && Math.Abs(p.Y)<1000000 && p.W>0 && p.W<1000000 && p.H>0 && p.H<1000000 &&
                Enum.IsDefined(typeof(Kind),p.Kind) && (p.Item=="" || Entries.Any(e=>e.Kind==p.Kind && e.Id==p.Item && !e.Deleted))) &&
                Pins.Select(p=>p.Key).Distinct().Count()==Pins.Count;
        }
    }
    public class Reminder {
        public string Id, Stamp;
        public bool Lead;
        public static IEnumerable<Reminder> Pending(Collection items, DateTime now) {
            foreach(var e in items.Entries.Where(i=>!i.Deleted && i.Remind && i.HasTime && i.Kind!=Kind.Notes)) {
                if (e.Complete(now) || (e.Kind==Kind.Tasks && !e.Dated) || (e.Kind==Kind.Habits && !e.Scheduled(now))) continue;
                var due=e.Kind==Kind.Habits ? now.Date.AddMinutes(e.Minutes) : e.Due;
                var stamp=Entry.Key(due)+"/"+e.Minutes;
                var diff=(now-due).TotalMinutes;
                if (diff>=0 && diff<15 && e.Alert!=stamp)
                    yield return new Reminder { Id=e.Id, Stamp=stamp };
                else if (e.Kind==Kind.Tasks && diff>=-5 && diff<0 && e.Early!=stamp && e.Alert!=stamp)
                    yield return new Reminder { Id=e.Id, Lead=true, Stamp=stamp };
            }
        }
    }
    public class Store {
        static readonly XmlSerializer Codec=new XmlSerializer(typeof(Collection));
        public readonly string PathName;
        public Collection Data {get;private set;}
        public bool Recovered {get;private set;}
        public event Action Changed;
        public Store(string folder) {
            Directory.CreateDirectory(folder);
            PathName=Path.Combine(folder,"workspace.xml");
            if (!File.Exists(PathName) && !File.Exists(PathName+".bak")) { Data=new Collection(); return; }
            try { Data=Load(PathName); }
            catch (Exception) {
                Data=Load(PathName+".bak"); Recovered=true;
                if(File.Exists(PathName)) File.Move(PathName,PathName+".damaged-"+Guid.NewGuid().ToString("N"));
                Write(Data);
            }
        }
        static Collection Load(string path) {
            using(var reader=XmlReader.Create(path,new XmlReaderSettings { DtdProcessing=DtdProcessing.Prohibit, XmlResolver=null })) {
                var data=(Collection)Codec.Deserialize(reader);
                if(!data.Valid()) throw new InvalidDataException("The saved data could not be validated.");
                return data;
            }
        }
        void Write(Collection c) {
            string temp=PathName+".new";
            using(var file=new FileStream(temp,FileMode.Create,FileAccess.Write,FileShare.None)) {
                using(var writer=XmlWriter.Create(file,new XmlWriterSettings {
                    Encoding=new UTF8Encoding(false),NewLineHandling=NewLineHandling.Entitize, CheckCharacters=true
                })) Codec.Serialize(writer,c);
                file.Flush(true);
            }
            if(File.Exists(PathName)) File.Replace(temp,PathName,PathName+".bak",true);
            else File.Move(temp,PathName);
        }
        public void Change(Action<Collection> action) {
            var fresh=Data.Copy();
            action(fresh);
            if(!fresh.Valid()) throw new InvalidDataException("The change could not be validated.");
            Write(fresh);
            Data=fresh;
            if(Changed!=null) Changed();
        }
    }
}
