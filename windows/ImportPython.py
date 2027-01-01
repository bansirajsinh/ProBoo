# Build a local pack from a user-supplied copy. Requires pypdfium2 and Pillow.
# No network calls, code evaluation or shell commands.
import argparse, io, re, zipfile
from collections import defaultdict
from pathlib import Path
from xml.etree import ElementTree as ET

import pypdfium2 as pdf

def index(doc):
    topics = []
    chapter = 0
    for page in range(10):
        for line in doc[page].get_textpage().get_text_bounded().splitlines():
            if line.startswith("Chapter "):
                chapter += 1
                group = line.split(": ",1)[1]+(" Programming" if chapter==18 else "")
                continue
            m = re.match(r'^(\d+)\.(\d+(?:\.\d+)?)\s*([^\d].*)',line)
            if not m:
                continue
            num = f"{chapter}.{m[2]}"
            if chapter==18 and m[3] in ("Managing Processes","Process Pools","Memory Sharing Basics","Concurrent Futures") and m[2].startswith("1."):
                num = "18.2."+m[2].split(".")[1]
            topics.append((num,m[3].strip(),group))
    if chapter!=18 or len(topics)!=371 or len(set(x[0] for x in topics))!=371:
        raise ValueError("Expected the 18-chapter, 371-topic index of this edition.")
    return topics

def page_lines(p):
    text=p.get_textpage()
    raw=text.get_text_range()
    lines=[]
    for m in re.finditer(r'[^\r\n]+',raw):
        s=re.sub(r'[\x00-\x08\x0b\x0c\x0e-\x1f]', '', m[0]).strip()
        if not s or s=="CodeWithNishchal":
            continue
        off=m.start()+len(m[0])-len(m[0].lstrip())
        if off>=text.count_chars():continue
        x,y,_,top=text.get_charbox(off)
        obj=text.get_textobj(off)
        size=obj.get_font_size() if obj else 14
        if size>65:continue
        if 12 < size < 17 and x >= 76 and off+len(s)<=text.count_chars():
            # PDFium inserts spaces to separate columns. Recover the wide gaps.
            gaps=[j for j in range(1,len(s)-1) if s[j]==" " and
                  text.get_charbox(off+j+1)[0]-text.get_charbox(off+j-1)[2]>11]
            for j in reversed(gaps):s=s[:j]+"   ·   "+s[j+1:]
        lines.append((top,x,size,s,None))
    for obj in p.get_objects(filter=[3]):
        x,y,right,top=obj.get_bounds()
        if right-x>10 and top-y>8:
            lines.append((top,x,0,"",obj))
    return sorted(lines,key=lambda a:(-a[0],a[1]))

def body_section(num):
    # Keep all index entries, including aliases whose printed numbers differ in the text.
    mapping={
        "9.2.2":"9.2.5","9.2.3":"9.2.9","9.2.4":"9.2.10","9.2.5":"9.2.12","9.2.6":"9.2.13",
        "9.3.2":"9.3.3","9.3.3":"9.3.4","9.3.4":"9.3.5","9.3.5":"9.3.6","9.3.6":"9.3.10",
        "9.3.7":"9.3.11","9.3.8":"9.3.12","9.3.9":"9.3","14.3.11":"14.3",
        "17.2.1":"17.2","18.2.4":"18.3","18.3.4":"18.4"
    }
    if num.startswith("17.2.") and num!="17.2.1":
        return "17.2."+str(int(num.split('.')[-1])-1)
    return mapping.get(num,num)

def compile_book(source,target):
    doc=pdf.PdfDocument(str(source))
    if len(doc)!=365:raise ValueError("This importer needs the 365-page edition.")
    topics=index(doc)
    extras,sections,intro=defaultdict(list),defaultdict(list),defaultdict(list)
    order=[]
    root=ET.Element("course",name="Python",credit="CodeWithNishchal",pages=str(len(doc)))
    chapter=pic=0
    current=None
    dest=Path(target)
    dest.parent.mkdir(parents=True,exist_ok=True)
    temp=dest.with_suffix(".work")
    with zipfile.ZipFile(temp,"w") as pack:
        for page_no in range(11,len(doc)+1):
            page=doc[page_no-1]
            blocks=page_lines(page)
            # Keep a full-page view for figures, tables and indentation.
            page_image=page.render(scale=1.94).to_pil()
            out=io.BytesIO()
            page_image.convert("RGB").save(out,"JPEG",quality=87)
            pack.writestr("pages/%s.jpg"%page_no,out.getvalue())
            code=False
            for y,x,size,s,image in blocks:
                if image is not None:
                    pic+=1
                    name=f"figures/{pic}.png"
                    output=io.BytesIO()
                    image.get_bitmap().to_pil().save(output,"PNG")
                    pack.writestr(name,output.getvalue())
                    item=("img",name,page_no)
                    code=False
                elif re.match(r'^Chapter \d+[.:]',s):
                    chapter=int(re.match(r'Chapter (\d+)',s)[1])
                    current=None
                    code=False
                    continue
                else:
                    g=re.match(r'^(\d+)\.(\d+(?:\.\d+)?)\s+(.+)',s)
                    if g and size>17 and (int(g[1])==chapter or chapter==17 and s.startswith("16.3.6")):
                        current=f"{chapter}.{g[2]}"
                        if s.startswith("14.1.1 OOPS"):current="14.1"
                        if current not in sections:order.append(current)
                        sections[current].append(("heading",s,page_no))
                        code=False
                        continue
                    if s=="PYTHON CODE":
                        code=True
                        continue
                    if code and (size>=18 or x<76 or s.lower().startswith(("output","error:","note:","explanation"))):
                        code=False
                    if code:
                        indent=max(0,round((x-79)/12.3))
                        item=("code","    "*indent+s,page_no)
                    elif size>17:item=("heading",s,page_no)
                    elif s.lower().startswith(("tip:","note:","important:","remember:","warning:","common mistake")):
                        item=("tip",s,page_no)
                    else:item=("p",s,page_no)
                if current:sections[current].append(item)
                else:intro[chapter].append(item)
            page.close()
        missing=[(n,body_section(n)) for n,_,_ in topics if not sections[body_section(n)]]
        if missing:raise ValueError(f"Unmapped topics {missing}")
        used=set(body_section(num) for num,_,_ in topics)
        for i,key in enumerate(order):
            if key not in used:
                parent=key.rsplit(".",1)[0]
                if parent not in used:parent=next(x for x in reversed(order[:i]) if x in used)
                extras[parent]+=sections[key]
        for num,title,group in topics:
            key=body_section(num)
            chapter=int(num.split(".")[0])
            raw=sections[key][:]
            if num==f"{chapter}.1":raw=intro[chapter]+raw
            raw+=extras[key]
            if len(raw)<3 and key+".1" in sections:raw+=sections[key+".1"]
            raw.sort(key=lambda a:a[2])
            topic=ET.SubElement(root,"lesson",id="py-"+num,n=num,title=title,group=group,
                start=str(raw[0][2]),end=str(raw[-1][2]))
            last=None
            previous=""
            for tag,content,page in raw:
                if last is not None and last.tag==tag and tag=="code":
                    last.text+="\n"+content
                elif last is not None and last.tag==tag=="p" and len(previous)>54 and "   ·   " not in previous+content and len(last.text)<300 and not last.text.endswith((".",":","?","!")) and not re.match(r'^(?:[•●]|\d+\. |Output|Example)',content):
                    last.text+=" "+content
                else:
                    last=ET.SubElement(topic,tag)
                    last.text=content
                previous=content
        pack.writestr("lessons.xml",ET.tostring(root,encoding="utf-8",xml_declaration=True),compress_type=zipfile.ZIP_DEFLATED)
    with zipfile.ZipFile(temp) as pack:
        if pack.testzip():raise ValueError("Damaged archive")
        assert len(ET.fromstring(pack.read("lessons.xml")))==len(topics)
    temp.replace(dest)
    print(f"Created {len(topics)} lessons, {chapter} chapters, {pic} figures and 355 page views.")

if __name__=="__main__":
    parser=argparse.ArgumentParser()
    parser.add_argument("source",type=Path)
    parser.add_argument("output",type=Path)
    args=parser.parse_args()
    compile_book(args.source,args.output)
