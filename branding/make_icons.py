from PIL import Image, ImageDraw
import os
im=Image.open('branding/logo.png').convert('RGB')
w,h=im.size
px=im.load()
# find tile bounds: pixels brighter than the near-black background
xs=[];ys=[]
for y in range(0,h,4):
    for x in range(0,w,4):
        r,g,b=px[x,y]
        if r+g+b>90: xs.append(x);ys.append(y)
box=(min(xs),min(ys),max(xs)+4,max(ys)+4)
t=im.crop(box); s=min(t.size); t=t.crop((0,0,s,s)).resize((512,512),Image.LANCZOS)
m=Image.new('L',(512,512),0); ImageDraw.Draw(m).rounded_rectangle((0,0,511,511),radius=112,fill=255)
t=t.convert('RGBA'); t.putalpha(m)
t.save('branding/logo_tile.png')
for d,sz in {'mdpi':48,'hdpi':72,'xhdpi':96,'xxhdpi':144,'xxxhdpi':192}.items():
    p=f'app/src/main/res/mipmap-{d}'; os.makedirs(p,exist_ok=True)
    t.resize((sz,sz),Image.LANCZOS).save(p+'/ic_launcher.png')
print(box)
