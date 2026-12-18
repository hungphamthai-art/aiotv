#!/usr/bin/env python3
"""Renders the NEXORA launcher icon and Android TV banner (PNG) from the vector emblem.
Needs rsvg-convert, fontTools and the Cinzel SemiBold font (core/designsystem/res/font)."""
import math, os, subprocess, sys
from fontTools.ttLib import TTFont

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
FONT = os.path.join(ROOT, 'core/designsystem/src/main/res/font/cinzel_semibold.ttf')

def emblem(k, glow=True):
    L = "68,78 82,64 82,140 68,140"; R = "132,122 118,136 118,60 132,60"; D = "68,78 82,64 132,122 118,136"
    ticks = ''.join(f'<line x1="{100+78*math.cos(math.radians(a)):.1f}" y1="{100+78*math.sin(math.radians(a)):.1f}" x2="{100+90*math.cos(math.radians(a)):.1f}" y2="{100+90*math.sin(math.radians(a)):.1f}" stroke="url(#sv{k})" stroke-width="1.6" stroke-linecap="round"/>' for a in (45, 135, 225, 315))
    rh = lambda x, y, s: f'<polygon points="{x-s},{y} {x},{y-s} {x+s},{y} {x},{y+s}" fill="url(#sv{k})"/>'
    g = f'<circle cx="100" cy="100" r="58" fill="#8055FF" fill-opacity="0.38" filter="url(#bl{k})"/>' if glow else ''
    return f'''<defs><linearGradient id="sv{k}" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#F4F6FA"/><stop offset="0.38" stop-color="#AEB4C2"/><stop offset="0.55" stop-color="#5A6070"/><stop offset="0.78" stop-color="#D5D9E2"/><stop offset="1" stop-color="#7D8394"/></linearGradient><linearGradient id="sd{k}" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="#C9CED8"/><stop offset="0.5" stop-color="#6C7282"/><stop offset="1" stop-color="#3B4050"/></linearGradient><radialGradient id="co{k}" cx="50%" cy="50%" r="55%"><stop offset="0" stop-color="#3A2470"/><stop offset="0.55" stop-color="#171126"/><stop offset="1" stop-color="#08090D"/></radialGradient><filter id="bl{k}" x="-60%" y="-60%" width="220%" height="220%"><feGaussianBlur stdDeviation="16"/></filter><filter id="sg{k}" x="-100%" y="-100%" width="300%" height="300%"><feGaussianBlur stdDeviation="2.5" result="b"/><feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter></defs>
{g}<circle cx="100" cy="100" r="84" fill="none" stroke="url(#sv{k})" stroke-width="1.6"/><circle cx="100" cy="100" r="76" fill="none" stroke="#AEB4C2" stroke-opacity="0.35" stroke-width="0.9" stroke-dasharray="1 5"/>{ticks}{rh(16,100,4.5)}{rh(184,100,4.5)}
<polygon points="100,8 166,100 100,192 34,100" fill="url(#co{k})" stroke="url(#sv{k})" stroke-width="2.4"/><polygon points="100,24 154,100 100,176 46,100" fill="none" stroke="#AEB4C2" stroke-opacity="0.28" stroke-width="0.9"/>
<polygon points="{D}" fill="url(#sd{k})"/><polygon points="{L}" fill="url(#sv{k})"/><polygon points="{R}" fill="url(#sv{k})"/><line x1="82" y1="64" x2="132" y2="122" stroke="#8055FF" stroke-width="1.2" stroke-opacity="0.9"/>
<path d="M100,0 L102.2,5.8 L108,8 L102.2,10.2 L100,16 L97.8,10.2 L92,8 L97.8,5.8 Z" fill="#CFE8FF" filter="url(#sg{k})"/>'''

BG = '<radialGradient id="bg" cx="50%" cy="45%" r="75%"><stop offset="0" stop-color="#1C1430"/><stop offset="0.55" stop-color="#0D0C16"/><stop offset="1" stop-color="#08090D"/></radialGradient>'

def wordmark(x, baseline, px):
    """NE + custom X + ORA, laid out from the font's own advance widths."""
    f = TTFont(FONT); upm = f['head'].unitsPerEm; cmap = f.getBestCmap(); hmtx = f['hmtx']
    adv = lambda ch: hmtx[cmap[ord(ch)]][0] * px / upm
    track = px * 0.2; cap = px * 0.70; xw = cap * 0.98
    out = []
    def text(s, x0):
        out.append(f'<text x="{x0:.1f}" y="{baseline:.1f}" font-family="Cinzel" font-weight="600" font-size="{px}" letter-spacing="{track:.1f}" fill="url(#wm)">{s}</text>')
        return x0 + sum(adv(c) + track for c in s)
    cx = text('NE', x)
    s = xw / 100; X0 = cx; Y0 = baseline - cap
    t = lambda pts: ' '.join(f'{X0+a*s:.1f},{Y0+b*s:.1f}' for a, b in pts)
    out.append(f'<polygon points="{t([(94,0),(100,0),(6,100),(0,100)])}" fill="url(#xv)"/>')
    out.append(f'<polygon points="{t([(0,0),(13,0),(100,100),(87,100)])}" fill="url(#wm)"/>')
    out.append(f'<polygon points="{t([(50,38),(62,50),(50,62),(38,50)])}" fill="#F4F6FA" stroke="#08090D" stroke-width="{3*s:.2f}"/>')
    end = text('ORA', X0 + xw + track)
    defs = ('<linearGradient id="wm" x1="0" y1="0" x2="0" y2="1" gradientUnits="userSpaceOnUse" '
            f'gradientTransform="translate(0 {Y0:.1f}) scale(1 {cap:.1f})"><stop offset="0" stop-color="#F4F6FA"/><stop offset="0.42" stop-color="#AEB4C2"/>'
            '<stop offset="0.58" stop-color="#646A7A"/><stop offset="0.8" stop-color="#D5D9E2"/><stop offset="1" stop-color="#9097A6"/></linearGradient>'
            '<linearGradient id="xv" x1="1" y1="0" x2="0" y2="1"><stop offset="0" stop-color="#B9A3FF"/><stop offset="1" stop-color="#5B34E0"/></linearGradient>')
    return defs, ''.join(out), end - track

def icon_svg():
    return f'<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 512 512"><defs>{BG}</defs><rect width="512" height="512" rx="0" fill="url(#bg)"/><g transform="translate(46 46) scale(2.1)">{emblem("i")}</g></svg>'

def banner_svg():
    W, H = 640, 360
    d, words, w = wordmark(0, 0, 64)
    em = 190; gap = 26; total = em + gap + w; x0 = (W - total) / 2
    d, words, _ = wordmark(x0 + em + gap, H / 2 + 64 * 0.35, 64)
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}"><defs>{BG}{d}</defs>'
            f'<rect width="{W}" height="{H}" fill="url(#bg)"/><g transform="translate({x0:.1f} {H/2-em/2:.1f}) scale({em/200})">{emblem("b")}</g>{words}</svg>')

def render(svg, out, w, h):
    tmp = out + '.svg'; open(tmp, 'w').write(svg)
    subprocess.run(['rsvg-convert', '-w', str(w), '-h', str(h), '-o', out, tmp], check=True); os.remove(tmp)

if __name__ == '__main__':
    res = os.path.join(ROOT, 'app/src/main/res')
    for d, m in (('mdpi', 1), ('hdpi', 1.5), ('xhdpi', 2), ('xxhdpi', 3), ('xxxhdpi', 4)):
        render(icon_svg(), f'{res}/drawable-{d}/ic_launcher.png', int(48*m), int(48*m))
        render(banner_svg(), f'{res}/drawable-{d}/banner.png', int(160*m), int(90*m))
    if len(sys.argv) > 1:
        render(icon_svg(), sys.argv[1] + '/icon.png', 512, 512); render(banner_svg(), sys.argv[1] + '/banner.png', 1280, 720)
