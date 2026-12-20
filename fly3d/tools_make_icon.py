from PIL import Image, ImageDraw
import math, os
S=512
img=Image.new('RGBA',(S,S),(0,0,0,0))
d=ImageDraw.Draw(img)
# 圆角深色底
d.rounded_rectangle([0,0,S-1,S-1],radius=110,fill=(18,22,25,255))
# 台面暖光
for i in range(60):
    r=int(300-i*4.2)
    a=int(10*(1-i/60))
    d.ellipse([S//2-r,S*0.55-r//2,S//2+r,S*0.55+r//2],fill=(120,80,40,a))
cx,cy=S*0.5,S*0.47
body=(232,168,96,255)
dark=(72,44,26,255)
# 腹部（下方大椭球，带体节）
for k,(w,h,y) in enumerate([(60,80,42),(68,86,10)]):
    d.ellipse([cx-w,cy+y-h//2,cx+w,cy+y+h//2],fill=body)
d.ellipse([cx-62,cy+2,cx+62,cy+86],fill=body)
for i in range(4):
    yy=cy+22+i*16
    d.arc([cx-58,cy+i*14-6,cx+58,cy+i*14+26],0,180,fill=dark,width=3)
# 胸
d.ellipse([cx-46,cy-58,cx+46,cy+16],fill=(214,150,84,255))
# 头
d.ellipse([cx-30,cy-92,cx+30,cy-36],fill=(206,142,78,255))
# 复眼
d.ellipse([cx-30,cy-80,cx-8,cy-52],fill=(150,36,30,255))
d.ellipse([cx+8,cy-80,cx+30,cy-52],fill=(150,36,30,255))
# 翅
d.polygon([(cx-18,cy-52),(cx-150,cy-96),(cx-120,cy-16)],fill=(210,230,240,110))
d.polygon([(cx+18,cy-52),(cx+150,cy-96),(cx+120,cy-16)],fill=(210,230,240,110))
# 腿
for sx in (-1,1):
    for i,(a0,a1) in enumerate([(-30,20),(0,40),(30,60)]):
        x0=cx+sx*40; y0=cy+a0
        x1=cx+sx*100; y1=cy+a1
        d.line([x0,y0,x1,y1],fill=(58,34,20,255),width=5)
        d.line([x1,y1,x1+sx*22,y1+16],fill=(58,34,20,255),width=4)
os.makedirs('res/mipmap-hdpi',exist_ok=True)
os.makedirs('res/mipmap-xxhdpi',exist_ok=True)
img.resize((72,72),Image.LANCZOS).save('res/mipmap-hdpi/ic_launcher.png')
img.resize((144,144),Image.LANCZOS).save('res/mipmap-xxhdpi/ic_launcher.png')
img.save('icon512.png')
print('icon ok')
