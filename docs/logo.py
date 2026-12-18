import cairo, math, sys
RED1=(1.0,0.27,0.33); RED2=(0.78,0.05,0.16)
def emblem(cr, cx, cy, r):
    """Open ring (all-in-one orbit) + rounded play triangle."""
    # ring
    lw=r*0.16
    g=cairo.LinearGradient(cx-r,cy-r,cx+r,cy+r)
    g.add_color_stop_rgba(0,1,1,1,1); g.add_color_stop_rgba(1,0.78,0.80,0.86,1)
    cr.set_source(g); cr.set_line_width(lw); cr.set_line_cap(cairo.LINE_CAP_ROUND)
    a0=math.radians(-35); a1=math.radians(-35+300)
    cr.new_path(); cr.arc(cx,cy,r-lw/2,a1-2*math.pi+0,a0) if False else cr.arc(cx,cy,r-lw/2,math.radians(-20),math.radians(-20+305)); cr.stroke()
    # accent dot at the gap (the "one")
    ang=math.radians(-20+305+27)
    dx=cx+(r-lw/2)*math.cos(ang); dy=cy+(r-lw/2)*math.sin(ang)
    cr.set_source_rgb(*RED1); cr.arc(dx,dy,lw*0.62,0,2*math.pi); cr.fill()
    # play triangle with rounded corners
    t=r*0.50; px=cx+t*0.12
    pts=[(px-t*0.55,cy-t*0.78),(px+t*0.85,cy),(px-t*0.55,cy+t*0.78)]
    rad=t*0.16
    cr.new_path()
    n=len(pts)
    for i in range(n):
        p0=pts[i-1]; p1=pts[i]; p2=pts[(i+1)%n]
        def towards(a,b,d):
            L=math.hypot(b[0]-a[0],b[1]-a[1]); return (a[0]+(b[0]-a[0])*d/L, a[1]+(b[1]-a[1])*d/L)
        s=towards(p1,p0,rad*1.6); e=towards(p1,p2,rad*1.6)
        if i==0: cr.move_to(*s)
        else: cr.line_to(*s)
        cr.curve_to(p1[0],p1[1],p1[0],p1[1],*e)
    cr.close_path()
    g=cairo.LinearGradient(px-t*0.55,cy-t*0.78,px+t*0.85,cy+t*0.78)
    g.add_color_stop_rgb(0,*RED1); g.add_color_stop_rgb(1,*RED2)
    cr.set_source(g); cr.fill()

def bg(cr,w,h,rounded=None):
    if rounded:
        r=rounded; cr.new_path()
        cr.arc(r,r,r,math.pi,1.5*math.pi); cr.arc(w-r,r,r,1.5*math.pi,0); cr.arc(w-r,h-r,r,0,0.5*math.pi); cr.arc(r,h-r,r,0.5*math.pi,math.pi); cr.close_path(); cr.clip()
    g=cairo.LinearGradient(0,0,0,h); g.add_color_stop_rgb(0,0.086,0.094,0.118); g.add_color_stop_rgb(1,0.035,0.039,0.051)
    cr.set_source(g); cr.paint()
    rg=cairo.RadialGradient(w*0.3,h*0.0,0,w*0.3,h*0.0,max(w,h)*0.9)
    rg.add_color_stop_rgba(0,1,1,1,0.07); rg.add_color_stop_rgba(1,1,1,1,0)
    cr.set_source(rg); cr.paint()

def text(cr,s,x,y,size,face,weight,rgb,spacing=0,alpha=1):
    cr.select_font_face(face,cairo.FONT_SLANT_NORMAL,weight)
    cr.set_font_size(size); cr.set_source_rgba(*rgb,alpha)
    for ch in s:
        cr.move_to(x,y); cr.show_text(ch); x+=cr.text_extents(ch).x_advance+spacing
    return x

def wordmark(cr,x,y,size):
    x=text(cr,"AIO",x,y,size,"Inter Display Black",cairo.FONT_WEIGHT_BOLD,(1,1,1),spacing=-size*0.02)
    x+=size*0.16
    x=text(cr,"TV",x,y,size,"Inter Display Medium",cairo.FONT_WEIGHT_NORMAL,(0.62,0.64,0.70),spacing=size*0.04)
    return x

def icon(path,S):
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,S,S); cr=cairo.Context(s)
    bg(cr,S,S,rounded=S*0.22); emblem(cr,S/2,S/2,S*0.33); s.write_to_png(path)

def banner(path,W,H,tag=True):
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W,H); cr=cairo.Context(s)
    bg(cr,W,H)
    r=H*0.24; cx=W*0.20; cy=H*0.5
    emblem(cr,cx,cy,r)
    fs=H*0.25
    wordmark(cr,cx+r+W*0.06,cy+fs*0.36 - (H*0.05 if tag else 0),fs)
    if tag: text(cr,"ONE APP. ALL ENTERTAINMENT.",cx+r+W*0.06,cy+H*0.20,H*0.046,"Inter",cairo.FONT_WEIGHT_BOLD,(0.62,0.64,0.70),spacing=H*0.008)
    s.write_to_png(path)

def splash(path,W,H):
    s=cairo.ImageSurface(cairo.FORMAT_ARGB32,W,H); cr=cairo.Context(s)
    cr.set_source_rgb(0.031,0.035,0.047); cr.paint()
    emblem(cr,W/2,H*0.42,H*0.13)
    fs=H*0.09
    # centered wordmark
    cr.select_font_face("Inter Display Black",0,1); cr.set_font_size(fs); w1=cr.text_extents("AIO").x_advance
    cr.select_font_face("Inter Display Medium",0,0); cr.set_font_size(fs); w2=cr.text_extents("TV").x_advance
    total=w1+fs*0.16+w2
    wordmark(cr,W/2-total/2,H*0.68,fs)
    s.write_to_png(path)

icon("/home/claude/art2/icon_1024.png",1024)
banner("/home/claude/art2/banner_1280.png",1280,720)
splash("/home/claude/art2/splash_1920.png",1920,1080)
