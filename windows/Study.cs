using System;
using System.Linq;
using System.Collections.Generic;

namespace ProBoo {
    // UTC deadlines continue across window changes, pause/resume, sleep and app restarts.
    public class FocusBlock {
        public string TaskId="",Title="";
        public int Minutes,PausedSeconds;
        public bool Break;
        public DateTime UntilUtc;
        public FocusBlock Copy(){return (FocusBlock)MemberwiseClone();}
        public static FocusBlock Start(Entry task,int minutes,bool rest,DateTime utc) {
            return new FocusBlock {TaskId=task==null?"":task.Id, Title=rest?"Break":task==null?"Independent study":task.Name,
                Minutes=minutes,Break=rest,UntilUtc=utc.AddMinutes(minutes)};
        }
        public int Remaining(DateTime utc) {
            return PausedSeconds>0?PausedSeconds:(int)Math.Max(0,Math.Min(Minutes*60,Math.Ceiling((UntilUtc-utc).TotalSeconds)));
        }
        public void PauseOrResume(DateTime utc) {
            if(PausedSeconds>0){UntilUtc=utc.AddSeconds(PausedSeconds);PausedSeconds=0;}
            else PausedSeconds=Remaining(utc);
        }
        public bool Valid(){return Minutes>=1 && Minutes<=180 && PausedSeconds>=0 && PausedSeconds<=Minutes*60 && Title!=null;}
    }
    public class StudyRecord {
        public string Id=Guid.NewGuid().ToString("N"),Title="",Details="",Topic="",Metric="",Seed="";
        public DateTime NextUtc=DateTime.MinValue,UpdatedUtc=DateTime.UtcNow;
        public bool Experiment,Lower,Deleted;
        public double Score;
        public int Level;
        static readonly int[] gaps={1,3,7,14,30,60};
        public StudyRecord Copy(){return (StudyRecord)MemberwiseClone();}
        public bool Valid(){
            return !String.IsNullOrWhiteSpace(Id) && !String.IsNullOrWhiteSpace(Title) && Title.Length<=240 &&
                Topic!=null && Details!=null && Level>=0 && Level<gaps.Length &&
                (Experiment? !String.IsNullOrWhiteSpace(Topic) && !String.IsNullOrWhiteSpace(Metric) &&
                    !Double.IsNaN(Score) && !Double.IsInfinity(Score):!String.IsNullOrWhiteSpace(Details));
        }
        public int Gap { get {return gaps[Level];} }
        public void Grade(int rating,DateTime utc) {
            if(Experiment || Deleted || NextUtc>utc)return;
            if(rating==0){Level=0;NextUtc=utc.AddMinutes(10);}
            else if(rating==1){Level=Math.Max(0,Level-1);NextUtc=utc.AddHours(6);}
            else {NextUtc=utc.AddDays(Gap);Level=Math.Min(Level+1,gaps.Length-1);}
        }
        public bool Comparable(StudyRecord other) {
            return Experiment && other.Experiment && !other.Deleted && Lower==other.Lower &&
                String.Equals(Topic,other.Topic,StringComparison.OrdinalIgnoreCase) &&
                String.Equals(Metric,other.Metric,StringComparison.OrdinalIgnoreCase);
        }
        public bool Best(IEnumerable<StudyRecord> pool) {
            var comparable=pool.Where(Comparable).ToArray();
            return comparable.Length>1 && comparable.All(x=>Lower?Score<=x.Score:Score>=x.Score);
        }
        static readonly string[][] samples={
            new[]{"ML","What is data leakage?","Information that would be unavailable at prediction time influences training or evaluation. Split before fitting preprocessing and keep the test set out of model selection."},
            new[]{"Python","How does a generator differ from a list?","A generator yields values on demand and is consumed as you iterate. A list materializes the values in memory and supports repeated indexing."},
            new[]{"Statistics","What does the median tell you when outliers distort the mean?","It locates the middle of the ordered sample. A few extreme values generally affect it less than the arithmetic mean."},
            new[]{"ML","When would you prioritize recall over precision?","When missing a positive is especially costly. Recall is true positives divided by all actual positives. Check the false positives your threshold introduces."},
            new[]{"SQL","How do WHERE and HAVING differ?","WHERE filters input rows before grouping. HAVING filters groups after aggregation."},
            new[]{"Algorithms","What makes binary search logarithmic?","Each comparison discards about half the remaining search space. This needs a sorted sequence or a monotone predicate."},
            new[]{"ML","Why evaluate a baseline model first?","A simple reference such as a constant prediction shows whether added model complexity improves the chosen metric on the same evaluation split."},
            new[]{"ML","What does high training accuracy with poor validation accuracy suggest?","Check for overfitting, distribution shift and errors in the split or preprocessing. Compare learning curves and inspect examples before changing the model."},
            new[]{"Python","Why can a mutable default argument cause a bug?","Python evaluates defaults when the function is defined. A list used as a default can retain mutations across calls. Use None and create a fresh list inside."},
            new[]{"ML","Why use a time-ordered validation split for forecasting?","Training on observations from after the validation period would expose future information. Reproduce the order in which predictions will actually be made."},
            new[]{"Statistics","What is the difference between standard deviation and standard error?","Standard deviation describes variability in observations. Standard error describes sampling variability of an estimator, such as a sample mean."},
            new[]{"Code review","What should a regression test prove?","It reproduces a specific failure on the old code and passes after the fix. Assert the behavior the caller relies on."}
        };
        public static int AddSamples(Collection d) {
            int added=0;
            foreach(var sample in samples) {
                if(d.Records.Any(x=>x.Seed==sample[1] || x.Title==sample[1]))continue;
                d.Records.Add(new StudyRecord {Topic=sample[0],Title=sample[1],Details=sample[2],Seed=sample[1]});added++;
            }
            return added;
        }
    }
}
