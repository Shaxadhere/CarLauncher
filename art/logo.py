# White-on-transparent emblem and lockup, app icons and splash art from the two logo pictures
from PIL import Image, ImageDraw, ImageFilter
R='app/src/main/res/'
def mask(p,box=None):
    g=Image.open(p).convert('L')
    if box: g=g.crop(box)
    g=g.resize((g.width*3,g.height*3),Image.LANCZOS).filter(ImageFilter.GaussianBlur(3)).point(lambda v:max(0,min(255,int((v-110)*7)))) # smooths jagged edges
    g=g.crop(g.point(lambda v:255 if v>40 else 0).getbbox()); return g
def white(m,w):
    m=m.resize((w,round(m.height*w/m.width)),Image.LANCZOS); o=Image.new('RGBA',m.size,(255,255,255,0)); o.putalpha(m); return o
e=mask('art/logo.png',(20,40,870,650)); l=mask('art/logo-with-name.jpg')
print(e.size,l.size)
white(e,400).save(R+'drawable-nodpi/emblem.png',optimize=True); white(l,500).save(R+'drawable-nodpi/lockup.png',optimize=True)
def centre(im,size,bg=(0,0,0,0)):
    o=Image.new('RGBA',(size,size),bg); o.alpha_composite(im,((size-im.width)//2,(size-im.height)//2)); return o
centre(white(e,250),432).save(R+'drawable-nodpi/icon_front.png',optimize=True)      # adaptive icon: 108dp canvas, 66dp safe
centre(white(l,350),576).save(R+'drawable-nodpi/splash_icon.png',optimize=True)    # Android 12 splash: 288dp canvas, 192dp visible circle
S=768; m=Image.new('L',(S,S),0); ImageDraw.Draw(m).rounded_rectangle((16,16,S-16,S-16),170,fill=255)
g=Image.linear_gradient('L').resize((S,S)); bg=Image.merge('RGB',[g.point(lambda v,a=a:int(a[0]+(a[1]-a[0])*v/255)) for a in ((44,10),(46,11),(50,13))]).convert('RGBA'); bg.putalpha(m)
bg.alpha_composite(white(e,540),((S-540)//2,(S-white(e,540).height)//2)); bg.resize((192,192),Image.LANCZOS).save(R+'mipmap-xxhdpi/ic_launcher.png')
