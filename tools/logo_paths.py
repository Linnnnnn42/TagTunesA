"""Generates the TagTunes logo's vector path: a 45-degree tag, pointed end to the top right, with a
tilted eighth note cut out of it. The note's head breaks through the tag's lower-left end, so the
outline there dips in along the note. Design units are a 100x100 square centered on (50, 50).

Prints the path data for a 108x108 viewport, the design scaled by the argument:
    python tools/logo_paths.py 0.7    # app/src/main/res/drawable/ic_launcher_foreground.xml
    python tools/logo_paths.py 0.8    # app/src/main/res/drawable/splash_logo.xml

The path is the tag minus the note, one outline (plus the hole of the note's part inside the tag
when the head doesn't reach the edge), so it reads right as a themed icon and on any background.
"""
import math
import sys

# ---- Design -------------------------------------------------------------------------------------

# The tag in its own coordinates: pointed end to the left, centered on the origin; rotated 135
# degrees about (50, 50) it points to the top right. Its corners are rounded by R.
TAG = [(-36, 0), (-22, -18), (30, -18), (30, 18), (-22, 18)]
R = 3.5
TAG_ROTATION = 135

# The note in its own coordinates: head (an ellipse tilted -20 degrees), stem, flag. Scaled by
# NOTE_SCALE and rotated NOTE_ROTATION about (52, 47), which lands on NOTE_CENTER.
HEAD_CENTER, HEAD_RX, HEAD_RY, HEAD_TILT = (47.0, 58.0), 8.0, 6.0, -20.0
STEM_WIDTH, STEM_TOP = 4.0, 31.0
FLAG = [((0.6, 6), (9, 7.5), (9.8, 16)), ((0.3, 3.5), (-1, 6.3), (-2.6, 8.5)), ((0.7, -6.3), (-2.3, -10.3), (-7.2, -11.4))]
NOTE_PIVOT, NOTE_CENTER, NOTE_SCALE, NOTE_ROTATION = (52.0, 47.0), (40.5, 53.6), 1.38, 20.0


def rot(p, deg):
    a = math.radians(deg)
    c, s = math.cos(a), math.sin(a)
    return (p[0] * c - p[1] * s, p[0] * s + p[1] * c)


def note_to_design(p):
    d = ((p[0] - NOTE_PIVOT[0]) * NOTE_SCALE, (p[1] - NOTE_PIVOT[1]) * NOTE_SCALE)
    r = rot(d, NOTE_ROTATION)
    return (NOTE_CENTER[0] + r[0], NOTE_CENTER[1] + r[1])


def tag_to_design(p):
    r = rot(p, TAG_ROTATION)
    return (50 + r[0], 50 + r[1])


def design_to_tag(p):
    return rot((p[0] - 50, p[1] - 50), -TAG_ROTATION)


def fmt(v):
    return ('%.3f' % v).rstrip('0').rstrip('.')


# ---- Geometry -----------------------------------------------------------------------------------
# Everything below is in design coordinates. Since the head's tilt and the note's rotation cancel,
# the head is an axis-aligned ellipse there; phi runs clockwise on screen (y points down).

HEAD_TILT_DESIGN = HEAD_TILT + NOTE_ROTATION
assert abs(HEAD_TILT_DESIGN) < 1e-9
HC = note_to_design(HEAD_CENTER)
HA, HB = HEAD_RX * NOTE_SCALE, HEAD_RY * NOTE_SCALE


def head_point(phi):
    return (HC[0] + HA * math.cos(phi), HC[1] + HB * math.sin(phi))


def head_phi(p):
    return math.atan2((p[1] - HC[1]) / HB, (p[0] - HC[0]) / HA)


def note_outline():
    """The note's outline, clockwise: a list of segments ('L', end), ('C', c1, c2, end) and
    ('A', end, phi_from, phi_to) (an arc of the head, clockwise), from its start point."""
    # Head in note coordinates, to find where the stem meets it.
    th = math.radians(HEAD_TILT)
    ax, bx = HEAD_RX * math.cos(th), -HEAD_RY * math.sin(th)
    ay, by = HEAD_RX * math.sin(th), HEAD_RY * math.cos(th)

    def ell(phi):
        return (HEAD_CENTER[0] + ax * math.cos(phi) + bx * math.sin(phi), HEAD_CENTER[1] + ay * math.cos(phi) + by * math.sin(phi))

    phi0 = math.atan2(bx, ax)
    amp = math.hypot(ax, bx)
    xr = HEAD_CENTER[0] + amp  # the stem's right edge touches the head's rightmost point
    xl = xr - STEM_WIDTH
    pr = ell(phi0)
    d = math.acos((xl - HEAD_CENTER[0]) / amp)
    pl = min((ell(phi0 + d), ell(phi0 - d)), key=lambda p: p[1])

    T = note_to_design
    start = T((xl, STEM_TOP))
    segs = [('L', T((xr, STEM_TOP)))]
    cur = (xr, STEM_TOP)
    for c1, c2, e in FLAG:
        p1 = (cur[0] + c1[0], cur[1] + c1[1])
        p2 = (cur[0] + c2[0], cur[1] + c2[1])
        cur = (cur[0] + e[0], cur[1] + e[1])
        segs.append(('C', T(p1), T(p2), T(cur)))
    segs.append(('L', T(pr)))
    a_from, a_to = head_phi(T(pr)), head_phi(T(pl))
    while a_to <= a_from:
        a_to += 2 * math.pi
    segs.append(('A', T(pl), a_from, a_to))
    segs.append(('L', start))
    return start, segs


def tag_corners():
    """For each tag vertex, where its rounded corner starts and ends (tag coordinates)."""
    n = len(TAG)
    cen = (sum(p[0] for p in TAG) / n, sum(p[1] for p in TAG) / n)

    def normal(a, b):
        dx, dy = b[0] - a[0], b[1] - a[1]
        length = math.hypot(dx, dy)
        nx, ny = dy / length, -dx / length
        mid = ((a[0] + b[0]) / 2, (a[1] + b[1]) / 2)
        if math.hypot(mid[0] + nx - cen[0], mid[1] + ny - cen[1]) < math.hypot(mid[0] - cen[0], mid[1] - cen[1]):
            nx, ny = -nx, -ny
        return (nx, ny)

    normals = [normal(TAG[i], TAG[(i + 1) % n]) for i in range(n)]
    corners = []
    for i, v in enumerate(TAG):
        nin, nout = normals[i - 1], normals[i]
        corners.append(((v[0] + R * nin[0], v[1] + R * nin[1]), (v[0] + R * nout[0], v[1] + R * nout[1])))
    return corners


def head_crossings(edge_x):
    """Where the head crosses the tag's flat end (the line x = edge_x in tag coordinates), as
    head angles in clockwise order, or None when it stays inside."""
    f = lambda phi: design_to_tag(head_point(phi))[0] - edge_x
    steps = 3600
    roots = []
    for i in range(steps):
        a, b = 2 * math.pi * i / steps, 2 * math.pi * (i + 1) / steps
        if (f(a) < 0) != (f(b) < 0):
            for _ in range(60):
                m = (a + b) / 2
                if (f(a) < 0) != (f(m) < 0):
                    b = m
                else:
                    a = m
            roots.append((a + b) / 2)
    if not roots:
        return None
    assert len(roots) == 2, roots
    return roots


# ---- Path ---------------------------------------------------------------------------------------

def glyph(scale, cx=54.0, cy=54.0):
    def out(p):
        return (cx + (p[0] - 50) * scale, cy + (p[1] - 50) * scale)

    def pt(p):
        q = out(p)
        return fmt(q[0]) + ',' + fmt(q[1])

    def arc_cmd(end, phi_from, phi_to):
        """The head's arc from phi_from to phi_to (either way round) as an SVG arc command."""
        span = phi_to - phi_from
        large = 1 if abs(span) > math.pi else 0
        sweep = 1 if span > 0 else 0
        return 'A%s,%s 0 %d,%d %s' % (fmt(HA * scale), fmt(HB * scale), large, sweep, pt(end))

    def seg_cmd(seg):
        if seg[0] == 'L':
            return 'L' + pt(seg[1])
        if seg[0] == 'C':
            return 'C' + pt(seg[1]) + ' ' + pt(seg[2]) + ' ' + pt(seg[3])
        return arc_cmd(seg[1], seg[2], seg[3])

    start, segs = note_outline()
    corners = tag_corners()
    rr = fmt(R * scale)
    flat_end = 2  # the edge from TAG[2] to TAG[3]: the tag's flat end, lower left once rotated
    edge_x = TAG[2][0] + R
    crossings = head_crossings(edge_x)

    # Tag outline, clockwise.
    s = ''
    for i, (a, b) in enumerate(corners):
        s += ('M' if i == 0 else 'L') + pt(tag_to_design(a))
        s += 'A%s,%s 0 0,1 %s' % (rr, rr, pt(tag_to_design(b)))
        if i == flat_end and crossings:
            # Along the flat end the outline dips in: from where the head leaves the tag, back
            # along the inside of the note's outline (counterclockwise, keeping the note out), to
            # where the head comes back in.
            arc_index = next(k for k, sg in enumerate(segs) if sg[0] == 'A')
            _, pl, a_from, a_to = segs[arc_index]
            norm = lambda phi: a_from + (phi - a_from) % (2 * math.pi)
            leave, back = sorted(norm(c) for c in crossings)
            assert a_from < leave < back < a_to
            p_leave, p_back = head_point(leave), head_point(back)
            # Going down the flat end, the outline must meet the head's exit point first.
            assert design_to_tag(p_leave)[1] < design_to_tag(p_back)[1]
            s += 'L' + pt(p_leave)
            # Reverse of: back -> Pl -> start -> ... -> Pr -> leave.
            pr = segs[arc_index - 1][1]
            s += arc_cmd(pr, leave, a_from)
            prev_points = [start] + [sg[-1] if sg[0] != 'A' else sg[1] for sg in segs[:-1]]
            for k in range(arc_index - 1, -1, -1):
                sg, begin = segs[k], prev_points[k]
                if sg[0] == 'L':
                    s += 'L' + pt(begin)
                else:
                    s += 'C' + pt(sg[2]) + ' ' + pt(sg[1]) + ' ' + pt(begin)
            s += 'L' + pt(pl)
            s += arc_cmd(p_back, a_to, back)
    s += 'Z'
    if not crossings:
        s += ' M' + pt(start) + ''.join(seg_cmd(sg) for sg in segs) + 'Z'
    return s


if __name__ == '__main__':
    print(glyph(float(sys.argv[1]) if len(sys.argv) > 1 else 0.8))
