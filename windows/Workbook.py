# Generate the original machine learning lessons only. No private pack or PDF input.
from pathlib import Path
from reportlab.pdfgen import canvas
from reportlab.lib.colors import HexColor
from reportlab.pdfbase import pdfmetrics as fonts
from reportlab.pdfbase.ttfonts import TTFont
from reportlab.lib.utils import simpleSplit
from reportlab.lib.pagesizes import A4
import os
base=Path(__file__).resolve().parent
dest=base/'build/release/ProBoo-ML-Workbook.pdf'
dest.parent.mkdir(exist_ok=True,parents=True)
for face,name in [('Body','calibri'),('Bold','calibrib'),('Mono','consola')]:
    fonts.registerFont(TTFont(face,str(Path(os.environ['WINDIR'])/'Fonts'/(name+'.ttf'))))
def lines(file):
    return (base/file).read_text(encoding='utf-8-sig').splitlines()
lessons=[]
groups=[]
out=iter(lines('Outputs.txt'))
for row in lines('Course.txt'):
    if not row:continue
    if row.startswith('@'):
        track,section=row.split('|')
        if track=='@ML':
            groups.append(section)
            seq=0
    else:
        output=next(out)
        if track=='@ML':
            seq+=1
            lessons.append((len(groups),seq,*row.split('|'),output))
assert len(lessons)==51
W,H=A4
c=canvas.Canvas(str(dest),pagesize=A4,pageCompression=1,invariant=1)
c.setTitle("Machine Learning in Python | ProBoo workbook")
c.setAuthor("ProBoo")
ink='#102340';green='#036B64';sky='#226899';muted='#4C6179';white='#FFFFFF';mint='#76F1CE'
def text(x,y,s,size=12,face='Body',color=ink,right=False):
    c.setFont(face,size);c.setFillColor(HexColor(color))
    (c.drawRightString if right else c.drawString)(x,H-y,str(s))
def box(x,y,w,h,color,r=0):
    c.setFillColor(HexColor(color))
    c.roundRect(x,H-y-h,w,h,r,fill=1,stroke=0)
def para(y,s,size=12,width=493,x=51,face='Body',color=ink,leading=1.34):
    for part in simpleSplit(s,face,size,width):
        text(x,y,part,size,face,color);y+=size*leading
    return y
def link(dest,x,y,w,h): c.linkRect('',dest,(x,H-y-h,x+w,H-y),relative=0,thickness=0)
def title(key,s,level=0):
    c.bookmarkPage(key)
    c.addOutlineEntry(s,key,level=level,closed=level==0)
def frame(tag,page):
    box(0,0,W,5,green)
    text(51,43,'PROBOO    /    MACHINE LEARNING',10,'Bold',green)
    text(W-51,43,tag,10,'Bold',muted,True)
    box(51,59,W-102,1,'#D4E3EE')
    box(51,789,W-102,1,'#D4E3EE')
    text(51,810,'CONTENTS',10,'Bold',green);link('contents',48,795,80,23)
    text(135,810,'READING LIST',10,'Bold',sky);link('books',131,795,93,23)
    text(W-51,810,'%02d   /   55'%page,10,'Bold',muted,True)
title('cover','Machine Learning in Python')
box(0,0,W,H,ink)
text(50,68,'PROBOO    /    LEARNING SERIES                                      01     ML',13,'Bold',mint)
text(47,176,'Machine Learning',55,'Bold',white)
text(47,237,'in Python',55,'Bold',white)
text(51,289,'51 hands-on lessons from a first prediction to deployment',18,'Body','#D8E9FA')
# A loss surface, with descent steps that approach the minimum.
for i in range(14):
    c.setStrokeColor(HexColor('#2B566D'));c.setLineWidth(.8)
    c.line(52+i*37.7,H-371,52+i*37.7,H-612)
for i in range(7):
    c.line(52,H-371-i*40,542,H-371-i*40)
def point(t):return (52+490*t,H-(590-526*(t-.625)**2))
c.setStrokeColor(HexColor('#67BDF9'));c.setLineWidth(2.3)
path=c.beginPath();path.moveTo(*point(0))
for i in range(1,201):path.lineTo(*point(i/200))
c.drawPath(path)
for i,t in enumerate([0,.25,.4,.49,.544,.576,.625]):
    c.setFillColor(HexColor(mint));c.circle(*point(t),5,fill=1,stroke=0)
text(52,347,'LOSS',10,'Bold',mint);text(543,637,'PARAMETER',10,'Bold',mint,True)
text(52,676,'Gradient descent',17,'Bold',white)
para(702,'Follow the dots toward lower error. In lesson 2.6 you will build the update rule and test what happens when the step is too large.',14,481,52,color='#D8E9FA')
box(52,761,160,38,mint,9);text(71,786,'Explore the lessons   >',13,'Bold',ink);link('contents',52,761,160,38)
c.showPage()
for ix,(lo,hi) in enumerate([(1,5),(6,11)]):
    title(['contents','contents2'][ix],'Contents '+str(ix+1))
    frame('COURSE MAP     /     '+str(ix+1),2+ix)
    text(51,98,['Start with the foundations','From evaluation to deployment'][ix],26,'Bold')
    if ix==0:
        y=para(128,'Use Python 3.10 with NumPy 2.2, pandas 2.3 and scikit-learn 1.7. Run each block in a fresh script. Try the question before reading the answer. Results can vary with library versions.',12)
    else:
        y=para(128,'Click a topic to open it. Use the footer to return here or find longer books and courses.',12)
    for group in range(lo,hi+1):
        y+=13
        text(51,y,'%02d    %s'%(group,groups[group-1]),13,'Bold',green);y+=19
        for i,row in enumerate(lessons):
            if row[0]!=group:continue
            text(61,y,str(group)+'.'+str(row[1]),10,'Bold',muted)
            text(98,y,row[2],11.7)
            text(W-52,y,str(i+4),11,'Bold',sky,True);link('l'+str(i),51,y-13,W-102,16)
            y+=16.1
    print('contents',ix,round(y));assert y<781
    if ix==0:
        text(51,763,'Continue to chapters 6–11  >',12,'Bold',sky);link('contents2',51,744,210,29)
    c.showPage()
bottom=[]
for i,(group,seq,name,body,code,tip,q,answer,task,value) in enumerate(lessons):
    if seq==1:title('g'+str(group),groups[group-1])
    title('l'+str(i),name,1)
    frame('%02d     /     %s'%(group,groups[group-1].upper()),4+i)
    text(51,86,'LESSON   %d.%d'%(group,seq),11,'Bold',green)
    size=min(26,490/fonts.stringWidth(name,'Bold',1))
    text(50,121,name,size,'Bold')
    y=para(150,body,12.5)
    program=code.split('~')
    output=value.split('~')
    font=min(10.8,451/max(fonts.stringWidth(s,'Mono',1) for s in program+output))
    assert font>8,(name,font)
    h=(len(program)+len(output))*font*1.29+75
    box(51,y,493,h,ink,11)
    text(69,y+21,'PYTHON   /   3',9,'Bold','#81C9FA')
    pos=y+41
    for s in program:
        text(69,pos,s,font,'Mono',white)
        pos+=font*1.29
    box(69,pos-2,452,0.6,'#43637A')
    text(69,pos+14,'EXAMPLE OUTPUT',9,'Bold',mint);pos+=31
    for s in output:
        text(69,pos,s,font,'Mono',mint)
        pos+=font*1.29
    y+=h+24
    text(51,y,'PRACTICAL TIP',10,'Bold',green)
    y=para(y+19,tip,12,color=muted)+13
    text(51,y,'QUICK CHECK',10,'Bold',sky)
    y=para(y+20,q,12.7,face='Bold')
    y=para(y+2,answer,12,color=muted)+5
    panel=41+len(simpleSplit(task,'Body',12,453))*16.1
    box(51,y,493,panel,'#E6F6F4',10)
    text(69,y+20,'TRY IT',10,'Bold',green)
    para(y+40,task,12,453,69)
    bottom.append((y+panel,name))
    c.showPage()
print('maximum',max(bottom));assert max(bottom)[0]<783
title('books','Books and courses')
frame('FURTHER STUDY',55)
text(51,105,'Books and courses',28,'Bold')
para(136,'Select a title to open the source in your browser. The first book pairs theory with Python labs. For deeper math, move to CS229. For neural networks, use the PyTorch book.',12)
for i,row in enumerate(lines('Reading.txt')):
    kind,name,url=row.split('|')
    y=205+i*43.5
    box(51,y-18,493,34,'#EDF4FA' if i%2==0 else '#F5F8FB',6)
    text(62,y+3,kind,9,'Bold',green)
    size=min(11.8,407/fonts.stringWidth(name,'Bold',1))
    text(119,y+3,name,size,'Bold',sky)
    c.linkURL(url,(51,H-y-16,544,H-y+18),relative=0,thickness=0)
c.showPage()
c.save()
print(dest)
