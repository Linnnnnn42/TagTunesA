"""Generates the TagTunes logo's vector path: a 45-degree tag, pointed end to the top right, with a
tilted eighth note cut out of it. Design units are a 100x100 square centered on (50, 50).

Prints the path data for a 108x108 viewport, the design scaled by the argument:
    python tools/logo_paths.py 0.8    # app/src/main/res/drawable/ic_launcher_foreground.xml
    python tools/logo_paths.py 0.72   # the white path in app/src/main/res/drawable/splash_logo.xml
"""
import math, sys

def rot(p, deg):
    a = math.radians(deg); c, s = math.cos(a), math.sin(a)
    return (p[0] * c - p[1] * s, p[0] * s + p[1] * c)

def note_to_design(p):
    d = ((p[0] - 52) * 1.38, (p[1] - 47) * 1.38)
    r = rot(d, 20)
    return (44.56 + r[0], 49.5 + r[1])

def tag_to_design(p):
    r = rot(p, 135)
    return (50 + r[0], 50 + r[1])

def fmt(v): return ('%.3f' % v).rstrip('0').rstrip('.')

def glyph(scale, cx=54.0, cy=54.0):
    """Path data in a viewport where the design's center lands on (cx, cy), scaled by [scale]."""
    def out(p): return (cx + (p[0] - 50) * scale, cy + (p[1] - 50) * scale)
    def pt(p): return fmt(p[0]) + ',' + fmt(p[1])
    parts = []
    # Tag: polygon outset by the stroke's half width with round corners.
    poly = [(-36, 0), (-22, -18), (30, -18), (30, 18), (-22, 18)]
    r = 3.5
    area = sum(poly[i][0] * poly[(i + 1) % 5][1] - poly[(i + 1) % 5][0] * poly[i][1] for i in range(5))
    cen = (sum(p[0] for p in poly) / 5, sum(p[1] for p in poly) / 5)
    def normal(a, b):
        dx, dy = b[0] - a[0], b[1] - a[1]; l = math.hypot(dx, dy)
        n = (dy / l, -dx / l)
        mid = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
        if (mid[0] + n[0] - cen[0]) ** 2 + (mid[1] + n[1] - cen[1]) ** 2 < (mid[0] - cen[0]) ** 2 + (mid[1] - cen[1]) ** 2:
            n = (-n[0], -n[1])
        return n
    sweep = 1 if area > 0 else 0
    n = len(poly)
    normals = [normal(poly[i], poly[(i + 1) % n]) for i in range(n)]
    rr = fmt(r * scale)
    seg = []
    for i in range(n):
        v = poly[i]; nin = normals[i - 1]; nout = normals[i]
        a = (v[0] + r * nin[0], v[1] + r * nin[1]); b = (v[0] + r * nout[0], v[1] + r * nout[1])
        a, b = out(tag_to_design(a)), out(tag_to_design(b))
        seg.append(('M' if i == 0 else 'L') + pt(a))
        seg.append('A%s,%s 0 0,%d %s' % (rr, rr, sweep, pt(b)))
    parts.append(''.join(seg) + 'Z')
    # Note: stem, flag and head as one outline.
    th = math.radians(-20); ecx, ecy, erx, ery = 47.0, 58.0, 8.0, 6.0
    ax, bx = erx * math.cos(th), -ery * math.sin(th)
    ay, by = erx * math.sin(th), ery * math.cos(th)
    def ell(phi): return (ecx + ax * math.cos(phi) + bx * math.sin(phi), ecy + ay * math.cos(phi) + by * math.sin(phi))
    phi0 = math.atan2(bx, ax); amp = math.hypot(ax, bx)
    xr = ecx + amp; xl = xr - 4.0
    pr = ell(phi0)
    d = math.acos((xl - ecx) / amp)
    pl = min((ell(phi0 + d), ell(phi0 - d)), key=lambda p: p[1])
    T = lambda p: out(note_to_design(p))
    cur = (xr, 31.0)
    flag = [((0.6, 6), (9, 7.5), (9.8, 16)), ((0.3, 3.5), (-1, 6.3), (-2.6, 8.5)), ((0.7, -6.3), (-2.3, -10.3), (-7.2, -11.4))]
    s = 'M' + pt(T((xl, 31.0))) + 'L' + pt(T(cur))
    for c1, c2, e in flag:
        p1 = (cur[0] + c1[0], cur[1] + c1[1]); p2 = (cur[0] + c2[0], cur[1] + c2[1]); pe = (cur[0] + e[0], cur[1] + e[1])
        s += 'C' + pt(T(p1)) + ' ' + pt(T(p2)) + ' ' + pt(T(pe))
        cur = pe
    k = 1.38 * scale
    s += 'L' + pt(T(pr)) + 'A%s,%s 0 1,1 %s' % (fmt(erx * k), fmt(ery * k), pt(T(pl))) + 'Z'
    # The ellipse's own tilt (-20) and the note's (20) cancel, so the arc has no x-axis rotation.
    parts.append(s)
    return ' '.join(parts)

if __name__ == '__main__':
    print(glyph(float(sys.argv[1]) if len(sys.argv) > 1 else 0.8))
