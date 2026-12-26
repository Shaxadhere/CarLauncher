# Cuts the car out of art/ct200h-black-original.webp (soft, blotchy background) into car.webp
from PIL import Image, ImageDraw, ImageFilter, ImageChops
im=Image.open('art/ct200h-black-original.webp').convert('RGBA'); W,H=im.size
# Outline traced on the right half (x from centre 447), mirrored. Drawn at 4x for smooth edges.
C=447
R=[(0,95),(70,97),(140,106),(200,122),(240,142),(268,172),(286,212),(299,262),(309,318),(315,380),(316,470),(312,560),
   (312,640),(311,760),(311,900),(312,1040),(316,1150),(322,1230),(327,1320),(329,1400),(326,1480),(316,1540),(303,1588),(284,1618),(250,1636),(190,1642),(100,1645),(0,1646)]
def spline(p,n=10):
    o=[]
    for i in range(len(p)-1):
        a,b,c,d=p[max(i-1,0)],p[i],p[i+1],p[min(i+2,len(p)-1)]
        for k in range(n):
            t=k/n; o.append(tuple(.5*(2*b[j]+(c[j]-a[j])*t+(2*a[j]-5*b[j]+4*c[j]-d[j])*t*t+(3*b[j]-a[j]-3*c[j]+d[j])*t**3) for j in (0,1)))
    return o+[p[-1]]
r=spline(R); q=4
body=[((C+x)*q,y*q) for x,y in r]+[((C-x)*q,y*q) for x,y in reversed(r)]
m=Image.new('L',(W*q,H*q),0); d=ImageDraw.Draw(m); d.polygon(body,fill=255)
M=spline([(300,585),(318,574),(345,566),(372,570),(390,584),(394,602),(390,618),(372,629),(345,631),(318,622),(300,612)])
for s in (1,-1): d.polygon([((C+s*x)*q,y*q) for x,y in M],fill=255)
m=m.resize((W,H),Image.LANCZOS)
flat=Image.new('RGBA',(W,H),(10,11,12,255)); flat.alpha_composite(im)
def cut(): 
    c=flat.copy(); c.putalpha(m); return c
if __name__=='__main__':
    c=cut()
    # Rim light: a black car on a dark dashboard needs an edge to be visible.
    inner=m.filter(ImageFilter.MinFilter(5)).filter(ImageFilter.GaussianBlur(2.2)); rim=ImageChops.subtract(m,inner).point(lambda v:int(v*.62))
    glow=Image.new('RGBA',(W,H),(205,215,225,255)); glow.putalpha(rim); c.alpha_composite(glow)
    # lift the darkest tones a little
    rgb=c.convert('RGB').point(lambda v:min(255,int(255*((v/255)**.80)+7))); rgb.putalpha(c.split()[3])
    # crop to the same margins the layout expects: car body fills the frame vertically with a small border
    box=(C-420,60,C+420,1682); out=rgb.crop(box)
    sh=Image.new('L',out.size,0); sh.paste(out.split()[3]); sh=sh.filter(ImageFilter.GaussianBlur(16)).point(lambda v:int(v*.65))
    base=Image.new('RGBA',out.size,(0,0,0,0)); base.putalpha(sh); base.alpha_composite(out)
    base=base.resize((base.width*1100//base.height,1100),Image.LANCZOS); print(base.size)
    base.save('app/src/main/res/drawable-nodpi/car.webp',quality=92,method=6); base.save('art/car.png')
