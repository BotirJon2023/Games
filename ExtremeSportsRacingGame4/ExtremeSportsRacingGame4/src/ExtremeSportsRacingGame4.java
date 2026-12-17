import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame4 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Downhill Mountain Bike — Extreme Sports Racing");
            frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
            frame.setResizable(false);
            GamePanel panel = new GamePanel();
            frame.add(panel);
            frame.pack();
            frame.setLocationRelativeTo(null);
            frame.setVisible(true);
            panel.requestFocusInWindow();
            panel.start();
        });
    }
}

final class Util {
    private Util() {}

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static double normalizeAngle(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    static Color alpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) clamp(a, 0, 255));
    }
}

class InputState {
    double throttle, steer;
    boolean boost;
}

class Particle {
    enum Kind { DUST, MUD, LEAF, CHIP, CONFETTI }

    double x, y, vx, vy, life, maxLife, size, growth, rot, spin;
    final Color color;
    final Kind kind;

    Particle(double x, double y, double vx, double vy, double life, double size, double growth, Color color, Kind kind) {
        this.x = x; this.y = y; this.vx = vx; this.vy = vy;
        this.life = life; this.maxLife = life;
        this.size = size; this.growth = growth;
        this.color = color; this.kind = kind;
        this.rot = Math.random() * Math.PI * 2;
        this.spin = (Math.random() - 0.5) * 12;
    }

    boolean update(double dt) {
        x += vx * dt;
        y += vy * dt;
        double d = Math.pow(kind == Kind.MUD ? 0.92 : 0.965, dt * 60);
        vx *= d; vy *= d;
        if (kind == Kind.CONFETTI) vy += 45 * dt;
        rot += spin * dt;
        size = Math.max(0.4, size + growth * dt);
        life -= dt;
        return life > 0;
    }

    double alpha() { return Util.clamp(life / maxLife, 0, 1); }
}

class ParticleSystem {
    private final List<Particle> particles = new ArrayList<>();

    synchronized void add(Particle p) { if (particles.size() < 1800) particles.add(p); }

    synchronized void update(double dt) { particles.removeIf(p -> !p.update(dt)); }

    synchronized void draw(Graphics2D g) {
        for (Particle p : particles) {
            g.setColor(Util.alpha(p.color, p.color.getAlpha() * p.alpha()));
            double s = p.size;
            if (p.kind == Particle.Kind.CONFETTI || p.kind == Particle.Kind.CHIP || p.kind == Particle.Kind.LEAF) {
                AffineTransform old = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(p.rot);
                if (p.kind == Particle.Kind.LEAF) g.fill(new Ellipse2D.Double(-s / 2, -s / 4, s, s / 2));
                else g.fill(new Rectangle2D.Double(-s / 2, -s / 3, s, s * 0.66));
                g.setTransform(old);
            } else {
                g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
            }
        }
    }

    void burst(double x, double y, int count, double speed, Color c, Particle.Kind kind, double size, double life) {
        for (int i = 0; i < count; i++) {
            double a = Math.random() * Math.PI * 2, sp = speed * (0.3 + Math.random() * 0.7);
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, life * (0.6 + Math.random() * 0.6),
                    size * (0.6 + Math.random() * 0.8), size * 0.5, c, kind));
        }
    }
}

class Track {
    final List<Point2D.Double> centerline;
    final List<Point2D.Double> normals = new ArrayList<>();
    final double[] cumulativeLength;
    final double totalLength, halfWidth, trackWidth, innerSign;

    Track(List<Point2D.Double> raw, int samples, double trackWidth) {
        this.trackWidth = trackWidth;
        this.halfWidth = trackWidth / 2;
        centerline = resample(raw, samples);
        int n = centerline.size();
        cumulativeLength = new double[n];
        for (int i = 1; i < n; i++) cumulativeLength[i] = cumulativeLength[i - 1] + centerline.get(i - 1).distance(centerline.get(i));
        totalLength = cumulativeLength[n - 1] + centerline.get(n - 1).distance(centerline.get(0));
        double area = 0;
        for (int i = 0; i < n; i++) {
            Point2D.Double prev = centerline.get((i - 1 + n) % n), next = centerline.get((i + 1) % n);
            double tx = next.x - prev.x, ty = next.y - prev.y, len = Math.max(1e-6, Math.hypot(tx, ty));
            normals.add(new Point2D.Double(-ty / len, tx / len));
            Point2D.Double a = centerline.get(i);
            area += a.x * next.y - next.x * a.y;
        }
        innerSign = area > 0 ? 1.0 : -1.0;
    }

    static List<Point2D.Double> chaikin(List<Point2D.Double> pts, int iterations) {
        List<Point2D.Double> cur = pts;
        for (int it = 0; it < iterations; it++) {
            List<Point2D.Double> nx = new ArrayList<>();
            for (int i = 0; i < cur.size(); i++) {
                Point2D.Double a = cur.get(i), b = cur.get((i + 1) % cur.size());
                nx.add(new Point2D.Double(a.x * 0.75 + b.x * 0.25, a.y * 0.75 + b.y * 0.25));
                nx.add(new Point2D.Double(a.x * 0.25 + b.x * 0.75, a.y * 0.25 + b.y * 0.75));
            }
            cur = nx;
        }
        return cur;
    }

    private static List<Point2D.Double> resample(List<Point2D.Double> raw, int samples) {
        int n = raw.size();
        double[] cum = new double[n + 1];
        for (int i = 0; i < n; i++) cum[i + 1] = cum[i] + raw.get(i).distance(raw.get((i + 1) % n));
        List<Point2D.Double> out = new ArrayList<>();
        int seg = 0;
        for (int k = 0; k < samples; k++) {
            double target = cum[n] * k / samples;
            while (seg < n - 1 && cum[seg + 1] < target) seg++;
            double segLen = cum[seg + 1] - cum[seg];
            double t = segLen < 1e-9 ? 0 : (target - cum[seg]) / segLen;
            Point2D.Double a = raw.get(seg), b = raw.get((seg + 1) % n);
            out.add(new Point2D.Double(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t));
        }
        return out;
    }

    int size() { return centerline.size(); }

    double tangentAngle(int i) {
        int n = size();
        Point2D.Double a = centerline.get(((i - 1) % n + n) % n), b = centerline.get(((i + 1) % n + n) % n);
        return Math.atan2(b.y - a.y, b.x - a.x);
    }

    int nearestIndex(double x, double y) {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < centerline.size(); i++) {
            double d = centerline.get(i).distanceSq(x, y);
            if (d < bestD) { bestD = d; best = i; }
        }
        return best;
    }

    double distanceToCenterline(double x, double y) {
        return centerline.get(nearestIndex(x, y)).distance(x, y);
    }

    double lateralOffset(int i, double x, double y) {
        Point2D.Double p = centerline.get(i), nr = normals.get(i);
        return (x - p.x) * nr.x + (y - p.y) * nr.y;
    }

    Point2D.Double pointAtOffset(int i, double offset) {
        int n = size();
        i = ((i % n) + n) % n;
        Point2D.Double p = centerline.get(i), nr = normals.get(i);
        return new Point2D.Double(p.x + nr.x * offset, p.y + nr.y * offset);
    }

    Path2D.Double offsetPath(double offset) {
        Path2D.Double path = new Path2D.Double();
        for (int i = 0; i < size(); i++) {
            Point2D.Double p = pointAtOffset(i, offset);
            if (i == 0) path.moveTo(p.x, p.y); else path.lineTo(p.x, p.y);
        }
        path.closePath();
        return path;
    }
}

class RootPatch {
    final int index, span;
    final double[][] roots;

    RootPatch(Track t, int index, Random r) {
        this.index = index;
        this.span = 6;
        roots = new double[5][];
        for (int k = 0; k < roots.length; k++) {
            int i = index - span + r.nextInt(span * 2);
            double a = t.tangentAngle(i) + Math.PI / 2 + (r.nextDouble() - 0.5) * 0.7;
            Point2D.Double c = t.pointAtOffset(i, (r.nextDouble() - 0.5) * t.halfWidth);
            double len = t.trackWidth * (0.7 + r.nextDouble() * 0.5);
            roots[k] = new double[]{c.x - Math.cos(a) * len / 2, c.y - Math.sin(a) * len / 2, c.x + Math.cos(a) * len / 2, c.y + Math.sin(a) * len / 2, r.nextDouble() * 10};
        }
    }

    boolean covers(int idx, int n) {
        int d = ((idx - index) % n + n) % n;
        return d <= span || d >= n - span;
    }

    void draw(Graphics2D g) {
        for (double[] rt : roots) {
            Path2D.Double p = new Path2D.Double();
            p.moveTo(rt[0], rt[1]);
            double mx = (rt[0] + rt[2]) / 2 + Math.sin(rt[4]) * 10, my = (rt[1] + rt[3]) / 2 + Math.cos(rt[4]) * 10;
            p.quadTo(mx, my, rt[2], rt[3]);
            g.setStroke(new BasicStroke(7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(60, 38, 22));
            g.draw(p);
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(128, 90, 56));
            g.draw(p);
            g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(70, 45, 26));
            g.draw(new Line2D.Double(mx, my, mx + Math.cos(rt[4]) * 12, my + Math.sin(rt[4]) * 12));
        }
        g.setStroke(new BasicStroke(1));
    }
}

class MudPuddle {
    final double x, y, rx, ry, ang;

    MudPuddle(double x, double y, double rx, double ry, double ang) { this.x = x; this.y = y; this.rx = rx; this.ry = ry; this.ang = ang; }

    boolean contains(double px, double py) {
        double dx = px - x, dy = py - y;
        double lx = dx * Math.cos(-ang) - dy * Math.sin(-ang), ly = dx * Math.sin(-ang) + dy * Math.cos(-ang);
        return (lx * lx) / (rx * rx) + (ly * ly) / (ry * ry) < 1;
    }

    void draw(Graphics2D g, double t) {
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(ang);
        g.setColor(new Color(70, 46, 26));
        g.fill(new Ellipse2D.Double(-rx - 3, -ry - 3, rx * 2 + 6, ry * 2 + 6));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(-rx * 0.3, -ry * 0.3), (float) rx,
                new float[]{0f, 1f}, new Color[]{new Color(120, 86, 52), new Color(84, 56, 32)}));
        g.fill(new Ellipse2D.Double(-rx, -ry, rx * 2, ry * 2));
        double rip = (t * 0.6) % 1.0;
        g.setColor(new Color(200, 170, 130, (int) (110 * (1 - rip))));
        g.draw(new Ellipse2D.Double(-rx * rip * 0.8, -ry * rip * 0.8, rx * rip * 1.6, ry * rip * 1.6));
        g.setColor(new Color(255, 240, 210, 90));
        g.fill(new Ellipse2D.Double(-rx * 0.5, -ry * 0.6, rx * 0.5, ry * 0.25));
        g.setTransform(old);
    }
}

class Tree {
    final double x, y, trunk, canopy, phase;
    final Color leaf;

    Tree(double x, double y, double trunk, double canopy, double phase, Color leaf) {
        this.x = x; this.y = y; this.trunk = trunk; this.canopy = canopy; this.phase = phase; this.leaf = leaf;
    }

    void drawTrunk(Graphics2D g) {
        g.setColor(new Color(20, 14, 8, 70));
        g.fill(new Ellipse2D.Double(x - canopy * 0.6 + 8, y - canopy * 0.5 + 10, canopy * 1.4, canopy * 1.1));
        g.setColor(new Color(74, 50, 32));
        g.fill(new Ellipse2D.Double(x - trunk, y - trunk, trunk * 2, trunk * 2));
    }

    void drawCanopy(Graphics2D g, double t) {
        double sway = Math.sin(t * 1.1 + phase) * 2.5;
        for (int k = 0; k < 4; k++) {
            double a = phase + k * 1.6;
            double cx = x + Math.cos(a) * canopy * 0.35 + sway, cy = y + Math.sin(a) * canopy * 0.3 - 4;
            double r = canopy * (0.55 + 0.1 * k % 3 * 0.1);
            g.setColor(Util.alpha(k % 2 == 0 ? leaf : leaf.darker(), 215));
            g.fill(new Ellipse2D.Double(cx - r, cy - r, r * 2, r * 2));
        }
        g.setColor(Util.alpha(leaf.brighter(), 150));
        g.fill(new Ellipse2D.Double(x - canopy * 0.35 + sway, y - canopy * 0.55, canopy * 0.5, canopy * 0.4));
    }
}

class Rider {
    double rescueTimer;
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped, inMud;
    double respawnTimer, lastArcLen, unwrappedDistance, finishTime = -1, spinTimer, ghostTimer, bumpCooldown, wobbleTimer, mudLevel, pedal;
    int lap, idx, lastRoot = -1;
    String msg = "";
    double msgTimer;
    Color msgColor = Color.WHITE;

    final Color jersey, frame, helmet;
    final String label;
    private final ParticleSystem particles;
    private double dustTimer;

    static final double MAX_SPEED = 360, MAX_REVERSE = -80, ACCEL = 270, BRAKE = 560, FRICTION = 120;
    static final double TURN_RATE = 3.6, GRIP = 7.5, BOOST_MULT = 1.4, RADIUS = 13;

    Rider(double x, double y, double angle, Color jersey, Color frame, Color helmet, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.jersey = jersey; this.frame = frame; this.helmet = helmet;
        this.label = label; this.particles = ps;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track, List<RootPatch> rootPatches, List<MudPuddle> mud, double time) {
        justLapped = false;
        if (msgTimer > 0) msgTimer -= dt;
        if (ghostTimer > 0) ghostTimer -= dt;
        if (bumpCooldown > 0) bumpCooldown -= dt;
        if (wobbleTimer > 0) wobbleTimer -= dt;
        mudLevel = Math.max(0, mudLevel - dt * 0.05);
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        idx = track.nearestIndex(x, y);
        boolean onTrack = Math.abs(track.lateralOffset(idx, x, y)) < track.halfWidth;
        boolean wasMud = inMud;
        inMud = false;
        for (MudPuddle m : mud) inMud |= m.contains(x, y);
        if (inMud && !wasMud && Math.abs(speed) > 60) {
            say("MUD!", new Color(200, 150, 90));
            mudLevel = Math.min(1, mudLevel + 0.35);
            particles.burst(x, y, 18, 160, new Color(96, 64, 36, 230), Particle.Kind.MUD, 6, 0.7);
            if (Math.abs(speed) > 250) wobbleTimer = Math.max(wobbleTimer, 0.8);
        }
        for (int k = 0; k < rootPatches.size(); k++) {
            RootPatch rp = rootPatches.get(k);
            if (rp.covers(idx, track.size()) && onTrack) {
                if (lastRoot != k && Math.abs(speed) > 140) {
                    double sev = Math.abs(speed) / MAX_SPEED;
                    wobbleTimer = Math.max(wobbleTimer, 0.5 + sev * 0.6);
                    particles.burst(x, y, 6, 90, new Color(120, 84, 50), Particle.Kind.CHIP, 3, 0.5);
                    if (sev > 0.8 && Math.random() < 0.45) {
                        spinOut(0.55);
                        damage(6 + sev * 8);
                        say("ROOT SNAG!", new Color(255, 120, 70));
                    } else {
                        say("ROOTS!", new Color(240, 210, 140));
                    }
                }
                lastRoot = k;
            } else if (lastRoot == k) {
                lastRoot = -1;
            }
        }

        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 6.5 * dt;
            speed *= Math.pow(0.94, dt * 60);
        } else {
            boosting = in.boost && boostFuel > 5 && in.throttle > 0;
            double slope = Math.sin(angle);
            double top = MAX_SPEED * (boosting ? BOOST_MULT : 1) * (onTrack ? 1 : 0.45) * (inMud ? 0.45 : 1)
                    * (1 + 0.12 * slope) * (wobbleTimer > 0 ? 0.8 : 1);
            if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1) * (inMud ? 0.5 : 1) * (1 + 0.25 * slope) * dt;
            else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt;
            else if (speed > 0) speed = Math.max(0, speed - FRICTION * (1 - 0.4 * slope) * dt);
            else speed = Math.min(0, speed + FRICTION * dt);
            if (speed > top) speed = Math.max(top, speed - (inMud ? 900 : BRAKE * 0.8) * dt);
            speed = Math.max(MAX_REVERSE, speed);
            double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.75, 1.0);
            double steer = in.steer;
            if (wobbleTimer > 0) steer += Math.sin(time * 26 + x * 0.05) * 0.9;
            angle += steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
        }
        double grip = inMud ? 1.8 : Math.max(3, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 3);
        if (wobbleTimer > 0) grip *= 0.6;
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (Math.cos(angle) * speed - vx) * blend;
        vy += (Math.sin(angle) * speed - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        pedal += Math.abs(speed) * dt * 0.08;

        idx = track.nearestIndex(x, y);
        double s = track.cumulativeLength[idx], delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;
        double offDist = Math.abs(track.lateralOffset(idx, x, y));
        rescueTimer = (offDist > track.halfWidth + 12 && Math.abs(speed) < 60) ? rescueTimer + dt : 0;
        if (rescueTimer > 2.5) {
            rescueTimer = 0;
            double keep = health;
            respawn(track);
            health = keep;
        }

        if (boosting) boostFuel = Math.max(0, boostFuel - 40 * dt);
        else boostFuel = Math.min(100, boostFuel + 12 * dt);
        emit(dt, onTrack);
    }

    private void emit(double dt, boolean onTrack) {
        dustTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (spd < 30 || dustTimer > 0) return;
        dustTimer = inMud ? 0.02 : 0.06;
        double rx = x - Math.cos(angle) * 14, ry = y - Math.sin(angle) * 14;
        if (inMud) {
            for (int k = 0; k < 2; k++) {
                double side = Math.random() < 0.5 ? -1 : 1;
                particles.add(new Particle(rx, ry, -vx * 0.3 - Math.sin(angle) * side * 90 + (Math.random() - 0.5) * 50,
                        -vy * 0.3 + Math.cos(angle) * side * 90 + (Math.random() - 0.5) * 50,
                        0.5 + Math.random() * 0.4, 3 + Math.random() * 4, 1, new Color(92, 60, 32, 240), Particle.Kind.MUD));
            }
            return;
        }
        Color c = onTrack ? new Color(170, 130, 90, 110) : new Color(150, 90, 40, 140);
        particles.add(new Particle(rx, ry, -vx * 0.12 + (Math.random() - 0.5) * 24, -vy * 0.12 + (Math.random() - 0.5) * 24,
                0.5, 4 + Math.random() * 4, 12, c, Particle.Kind.DUST));
        if (!onTrack && Math.random() < 0.6) {
            Color[] lc = {new Color(220, 110, 30), new Color(240, 180, 40), new Color(180, 50, 30)};
            particles.add(new Particle(rx, ry, -vx * 0.3 + (Math.random() - 0.5) * 80, -vy * 0.3 + (Math.random() - 0.5) * 80,
                    0.8, 6, 0, lc[(int) (Math.random() * lc.length)], Particle.Kind.LEAF));
        }
        if (boosting) {
            particles.add(new Particle(rx, ry, -vx * 0.2, -vy * 0.2, 0.35, 6, 8, new Color(255, 220, 120, 200), Particle.Kind.DUST));
        }
    }

    private void say(String m, Color c) { msg = m; msgColor = c; msgTimer = 1.1; }

    void damage(double amount) {
        if (!alive) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.0;
            particles.burst(x, y, 24, 150, new Color(140, 100, 60), Particle.Kind.DUST, 8, 0.9);
            particles.burst(x, y, 16, 140, new Color(230, 120, 30), Particle.Kind.LEAF, 6, 1.2);
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = 0; vx = 0; vy = 0; spinTimer = 0; wobbleTimer = 0;
        ghostTimer = 1.8;
        int i = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(i);
        x = p.x; y = p.y;
        angle = track.tangentAngle(i);
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    void draw(Graphics2D g, double time) {
        if (!alive || (ghostTimer > 0 && ((int) (time * 12)) % 2 == 0)) return;
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(angle);
        if (wobbleTimer > 0) g.rotate(Math.sin(time * 30) * 0.18 * Math.min(1, wobbleTimer * 2));
        g.setColor(new Color(20, 14, 8, 80));
        g.fill(new Ellipse2D.Double(-18, -5, 40, 14));
        g.setColor(new Color(25, 25, 25));
        g.fill(new RoundRectangle2D.Double(-21, -2.5, 15, 5, 5, 5));
        g.fill(new RoundRectangle2D.Double(7, -2.5, 15, 5, 5, 5));
        g.setColor(new Color(150, 150, 150));
        g.draw(new Line2D.Double(-19, 0, -8, 0));
        g.draw(new Line2D.Double(9, 0, 20, 0));
        g.setColor(frame);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-13, 0, 11, 0));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(40, 40, 44));
        g.draw(new Line2D.Double(8, -12, 8, 12));
        double pf = Math.sin(pedal) * 4;
        g.setColor(new Color(30, 30, 36));
        g.fill(new Ellipse2D.Double(-4 + pf, -9, 6, 4));
        g.fill(new Ellipse2D.Double(-4 - pf, 5, 6, 4));
        g.setColor(jersey);
        g.fill(new Ellipse2D.Double(-10, -7, 14, 14));
        g.setColor(new Color(50, 50, 60));
        g.fill(new RoundRectangle2D.Double(-12, -5, 7, 10, 3, 3));
        g.setColor(jersey);
        g.setStroke(new BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-1, -5, 7, -11));
        g.draw(new Line2D.Double(-1, 5, 7, 11));
        g.setStroke(new BasicStroke(1));
        g.setColor(helmet);
        g.fill(new Ellipse2D.Double(-4, -5, 10, 10));
        g.setColor(helmet.darker());
        g.fill(new Arc2D.Double(-4, -5, 10, 10, -50, 100, Arc2D.CHORD));
        g.setColor(new Color(255, 255, 255, 160));
        g.draw(new Line2D.Double(-2, 0, 3, 0));
        if (mudLevel > 0.05) {
            g.setColor(new Color(90, 60, 30, (int) (200 * mudLevel)));
            g.fill(new Ellipse2D.Double(-9, -6, 5, 4));
            g.fill(new Ellipse2D.Double(-5, 3, 6, 4));
            g.fill(new Ellipse2D.Double(2, -3, 3, 3));
            g.fill(new Ellipse2D.Double(-18, -2, 6, 4));
        }
        g.setTransform(old);

        double hp = Util.clamp(health / 100.0, 0, 1);
        int by = (int) y - 27;
        g.setColor(new Color(0, 0, 0, 110));
        g.fillRect((int) x - 17, by, 34, 5);
        g.setColor(hp > 0.5 ? new Color(120, 210, 80) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 16, by + 1, (int) (32 * hp), 3);
        if (msgTimer > 0) {
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            int w = g.getFontMetrics().stringWidth(msg);
            int my = (int) (by - 6 - (1.1 - msgTimer) * 16);
            double a = Util.clamp(msgTimer, 0, 1);
            g.setColor(new Color(20, 10, 0, (int) (180 * a)));
            g.drawString(msg, (int) x - w / 2 + 1, my + 1);
            g.setColor(Util.alpha(msgColor, 255 * a));
            g.drawString(msg, (int) x - w / 2, my);
        }
    }
}

class AIDriver {
    private final Rider me;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer, lane;
    private double reverseSteer = 1;
    private final int[] mudIdx;
    private final double[] mudOff;
    private final int[] rootIdx;

    AIDriver(Rider me, Track track, List<MudPuddle> mud, List<RootPatch> roots) {
        this.me = me;
        this.track = track;
        mudIdx = new int[mud.size()];
        mudOff = new double[mud.size()];
        for (int k = 0; k < mud.size(); k++) {
            MudPuddle m = mud.get(k);
            mudIdx[k] = track.nearestIndex(m.x, m.y);
            mudOff[k] = track.lateralOffset(mudIdx[k], m.x, m.y);
        }
        rootIdx = new int[roots.size()];
        for (int k = 0; k < roots.size(); k++) rootIdx[k] = roots.get(k).index;
    }

    InputState think(double dt, Rider rival) {
        InputState in = new InputState();
        in.throttle = 1;
        if (reverseTimer > 0) { reverseTimer -= dt; in.throttle = -1; in.steer = reverseSteer; return in; }
        stuckTimer = Math.abs(me.speed) < 20 && me.alive ? stuckTimer + dt : 0;
        if (stuckTimer > 1.2) { stuckTimer = 0; reverseTimer = 1.1; reverseSteer = -reverseSteer; }
        int n = track.size(), i = track.nearestIndex(me.x, me.y);
        double wantLane = 0;
        int best = Integer.MAX_VALUE;
        for (int k = 0; k < mudIdx.length; k++) {
            int gap = ((mudIdx[k] - i) % n + n) % n;
            if (gap < 45 && gap < best) { best = gap; wantLane = -Math.signum(mudOff[k]) * track.halfWidth * 0.5; }
        }
        lane += (wantLane - lane) * Math.min(1, dt * 4);
        Point2D.Double target = track.pointAtOffset(i + 13, lane);
        double diff = Util.normalizeAngle(Math.atan2(target.y - me.y, target.x - me.x) - me.angle);
        if (rival.alive) {
            double dx = rival.x - me.x, dy = rival.y - me.y;
            if (Math.hypot(dx, dy) < 45) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - me.angle);
                if (Math.abs(a) < 0.5) diff += a < 0 ? 0.3 : -0.3;
            }
        }
        double ahead = Math.abs(Util.normalizeAngle(track.tangentAngle((i + 30) % n) - track.tangentAngle(i)));
        double ahead2 = Math.abs(Util.normalizeAngle(track.tangentAngle((i + 55) % n) - track.tangentAngle((i + 25) % n)));
        double want = Util.clamp(390 - Math.max(ahead, ahead2) * 140, 130, 420);
        for (int r : rootIdx) {
            int gap = ((r - i) % n + n) % n;
            if (gap < 30) want = Math.min(want, 260);
        }
        in.steer = Util.clamp(diff * 2.0, -1, 1);
        in.throttle = me.speed > want + 25 ? -1 : me.speed > want ? 0 : 1;
        if (Math.abs(diff) > 1.3) in.throttle = 0.3;
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && ahead < 0.2 && ahead2 < 0.2 && boostCooldown <= 0 && Math.random() < 0.02) boostCooldown = 2.2;
        in.boost = boostCooldown > 1.5;
        return in;
    }
}

class GamePanel extends JPanel implements Runnable, KeyListener {
    static final int W = 1280, H = 720, TOTAL_LAPS = 3;

    private enum State { MENU, COUNTDOWN, RACING, FINISHED }

    private volatile State state = State.MENU;
    private volatile boolean vsAI = true, running = true;
    private Thread thread;
    private final Object lock = new Object();
    private final Set<Integer> keys = Collections.synchronizedSet(new HashSet<>());

    private final Track track;
    private final List<RootPatch> roots = new ArrayList<>();
    private final List<MudPuddle> mud = new ArrayList<>();
    private final List<Tree> trees = new ArrayList<>();
    private volatile List<Rider> riders = new ArrayList<>();
    private volatile ParticleSystem particles = new ParticleSystem();
    private volatile AIDriver ai;
    private volatile double countdownTimer, raceTime, time, finishGrace, gust;
    private final BufferedImage staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private final double[] leafX = new double[90], leafY = new double[90], leafR = new double[90], leafP = new double[90];
    private final Color[] leafC = new Color[90];

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        double[][] ctrl = {
                {660, 618}, {1060, 630}, {1150, 575}, {1150, 190}, {1070, 135}, {260, 150}, {118, 225}, {260, 300},
                {880, 300}, {1012, 375}, {880, 450}, {260, 450}, {118, 525}, {260, 600}};
        List<Point2D.Double> poly = new ArrayList<>();
        for (double[] c : ctrl) poly.add(new Point2D.Double(c[0], c[1]));
        track = new Track(Track.chaikin(poly, 4), 900, 78);
        int n = track.size();
        Random r = new Random(44);
        double[] rootAt = {0.12, 0.30, 0.47, 0.62, 0.78, 0.92};
        for (double f : rootAt) roots.add(new RootPatch(track, (int) (n * f), r));
        double[] mudAt = {0.06, 0.22, 0.38, 0.55, 0.70, 0.86};
        for (int k = 0; k < mudAt.length; k++) {
            int i = (int) (n * mudAt[k]);
            Point2D.Double p = track.pointAtOffset(i, (k % 2 == 0 ? 1 : -1) * track.halfWidth * 0.42);
            mud.add(new MudPuddle(p.x, p.y, 26 + r.nextInt(8), 15 + r.nextInt(5), track.tangentAngle(i)));
        }
        Color[] autumn = {new Color(214, 92, 28), new Color(232, 160, 36), new Color(178, 44, 30), new Color(200, 130, 40), new Color(120, 130, 40)};
        for (double gy = 96; gy < H; gy += 40) {
            for (double gx = 10; gx < W; gx += 40) {
                double x = gx + r.nextDouble() * 26, y = gy + r.nextDouble() * 26;
                if (r.nextDouble() > 0.72) continue;
                if (track.distanceToCenterline(x, y) < track.halfWidth + 22) continue;
                trees.add(new Tree(x, y, 7 + r.nextDouble() * 3, 20 + r.nextDouble() * 10, r.nextDouble() * 6, autumn[r.nextInt(autumn.length)]));
            }
        }
        for (int i = 0; i < leafX.length; i++) {
            leafX[i] = r.nextDouble() * W; leafY[i] = r.nextDouble() * H;
            leafR[i] = r.nextDouble() * 6; leafP[i] = r.nextDouble() * 6;
            leafC[i] = autumn[r.nextInt(autumn.length)];
        }
        renderStaticLayer();
    }

    private void renderStaticLayer() {
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(86, 70, 40), W, H, new Color(60, 52, 30)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(8);
        Color[] litter = {new Color(160, 80, 30, 120), new Color(190, 140, 40, 120), new Color(120, 40, 20, 120), new Color(70, 90, 40, 120)};
        for (int i = 0; i < 3500; i++) {
            g.setColor(litter[r.nextInt(litter.length)]);
            double x = r.nextInt(W), y = r.nextInt(H), s = 3 + r.nextInt(5);
            AffineTransform old = g.getTransform();
            g.translate(x, y);
            g.rotate(r.nextDouble() * 6);
            g.fill(new Ellipse2D.Double(-s / 2, -s / 4, s, s / 2));
            g.setTransform(old);
        }
        g.setStroke(new BasicStroke((float) track.trackWidth + 12, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(70, 50, 30));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(150, 112, 72));
        g.draw(track.offsetPath(0));
        Shape road = new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(track.offsetPath(0));
        Shape clip = g.getClip();
        g.setClip(road);
        for (int i = 0; i < 2500; i++) {
            g.setColor(r.nextBoolean() ? new Color(120, 88, 56, 120) : new Color(186, 150, 104, 120));
            int s = 1 + r.nextInt(4);
            g.fillOval(r.nextInt(W), r.nextInt(H), s, s);
        }
        for (int i = 0; i < 120; i++) {
            g.setColor(new Color(140, 136, 128));
            double x = r.nextInt(W), y = r.nextInt(H);
            g.fill(new Ellipse2D.Double(x, y, 4 + r.nextInt(4), 3 + r.nextInt(3)));
        }
        g.setClip(clip);
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[]{18, 12}, 0));
        g.setColor(new Color(110, 80, 50, 150));
        g.draw(track.offsetPath(-8));
        g.draw(track.offsetPath(10));
        g.setStroke(new BasicStroke(1));
        int n = track.size();
        for (int i = 0; i < n; i += 20) {
            for (int side = -1; side <= 1; side += 2) {
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 5));
                g.setColor(new Color(60, 40, 24));
                g.fill(new Rectangle2D.Double(p.x - 1.5, p.y - 1.5, 3, 3));
                g.setColor(new Color(250, 120, 30));
                g.fill(new Rectangle2D.Double(p.x - 1, p.y - 6, 2, 5));
            }
        }
        Point2D.Double s1 = track.pointAtOffset(0, -track.halfWidth), s2 = track.pointAtOffset(0, track.halfWidth);
        for (int k = 0; k < 8; k++) {
            for (int row = 0; row < 2; row++) {
                double t = (k + 0.5) / 8, px = s1.x + (s2.x - s1.x) * t, py = s1.y + (s2.y - s1.y) * t;
                g.setColor((k + row) % 2 == 0 ? Color.WHITE : new Color(20, 20, 20));
                g.fill(new Rectangle2D.Double(px - 9.6 + row * 9.6, py - 4.8, 9.6, 9.6));
            }
        }
        for (RootPatch rp : roots) rp.draw(g);
        g.dispose();
    }

    private void setupRace() {
        synchronized (lock) {
            ParticleSystem ps = new ParticleSystem();
            double ang = track.tangentAngle(4);
            Point2D.Double a = track.pointAtOffset(4, -18), b = track.pointAtOffset(4, 18);
            Rider p1 = new Rider(a.x, a.y, ang, new Color(40, 170, 230), new Color(240, 240, 240), new Color(250, 210, 40), "1", ps);
            Rider p2 = new Rider(b.x, b.y, ang, new Color(230, 60, 90), new Color(30, 30, 30), new Color(250, 250, 250), vsAI ? "CPU" : "2", ps);
            List<Rider> list = new ArrayList<>();
            for (Rider k : new Rider[]{p1, p2}) {
                k.idx = track.nearestIndex(k.x, k.y);
                k.lastArcLen = track.cumulativeLength[k.idx];
                list.add(k);
            }
            particles = ps;
            riders = list;
            ai = vsAI ? new AIDriver(p2, track, mud, roots) : null;
            countdownTimer = 3.999;
            raceTime = 0;
            finishGrace = 0;
            state = State.COUNTDOWN;
        }
    }

    public void start() {
        thread = new Thread(this, "game-loop");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void run() {
        long last = System.nanoTime();
        double acc = 0, dt = 1.0 / 60.0;
        while (running) {
            long now = System.nanoTime();
            acc += Math.min(0.25, (now - last) / 1e9);
            last = now;
            while (acc >= dt) {
                synchronized (lock) { update(dt); }
                acc -= dt;
            }
            repaint();
            long sleep = 16 - (System.nanoTime() - now) / 1_000_000;
            try { if (sleep > 0) Thread.sleep(sleep); } catch (InterruptedException e) { return; }
        }
    }

    private void update(double dt) {
        time += dt;
        gust = Math.max(0, Math.sin(time * 0.35)) * Math.max(0, Math.sin(time * 1.3));
        for (int i = 0; i < leafX.length; i++) {
            leafY[i] += (28 + 12 * Math.sin(leafP[i])) * dt;
            leafX[i] += (Math.sin(time * 1.7 + leafP[i]) * 30 + 20 + gust * 160) * dt;
            leafR[i] += (1.5 + gust * 4) * dt;
            if (leafY[i] > H + 10) { leafY[i] = -10; leafX[i] = Math.random() * W; }
            if (leafX[i] > W + 10) leafX[i] = -10;
        }
        if (state == State.COUNTDOWN) {
            countdownTimer -= dt;
            if (countdownTimer <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        } else if (state == State.FINISHED && Math.random() < 0.25) {
            Color[] cc = {new Color(255, 120, 40), new Color(255, 220, 40), new Color(60, 180, 255), new Color(120, 230, 90)};
            particles.add(new Particle(Math.random() * W, 90, (Math.random() - 0.5) * 60, 40 + Math.random() * 80, 4, 6, 0,
                    cc[(int) (Math.random() * cc.length)], Particle.Kind.CONFETTI));
        }
        particles.update(dt);
    }

    private InputState readKeys(int up, int down, int left, int right, int boost) {
        InputState in = new InputState();
        in.throttle = keys.contains(up) ? 1 : keys.contains(down) ? -1 : 0;
        in.steer = keys.contains(left) ? -1 : keys.contains(right) ? 1 : 0;
        in.boost = keys.contains(boost);
        return in;
    }

    private void updateRace(double dt) {
        raceTime += dt;
        Rider p1 = riders.get(0), p2 = riders.get(1);
        InputState in1 = readKeys(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = ai != null ? ai.think(dt, p1)
                : readKeys(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        p1.update(dt, in1, track, roots, mud, time);
        p2.update(dt, in2, track, roots, mud, time);
        collideRiders(p1, p2);
        for (Rider b : riders) {
            for (Tree t : trees) collideTree(b, t);
            if (b.x < 12 || b.x > W - 12) { b.vx = -b.vx * 0.4; b.speed *= 0.5; }
            if (b.y < 92 || b.y > H - 12) { b.vy = -b.vy * 0.4; b.speed *= 0.5; }
            b.x = Util.clamp(b.x, 12, W - 12);
            b.y = Util.clamp(b.y, 92, H - 12);
            if (b.justLapped && !b.finished) {
                Point2D.Double s = track.centerline.get(0);
                particles.burst(s.x, s.y, 30, 160, new Color(255, 200, 60), Particle.Kind.CONFETTI, 5, 1.2);
            }
            if (!b.finished && b.lap >= TOTAL_LAPS) { b.finished = true; b.finishTime = raceTime; }
        }
        if (p1.finished || p2.finished) finishGrace += dt;
        if ((p1.finished && p2.finished) || finishGrace > 20) state = State.FINISHED;
    }

    private void collideRiders(Rider a, Rider b) {
        if (!a.alive || !b.alive || a.ghostTimer > 0 || b.ghostTimer > 0) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = a.radius() + b.radius();
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
            a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
            double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
            if (rel < 70 || a.bumpCooldown > 0) return;
            a.bumpCooldown = 0.5; b.bumpCooldown = 0.5;
            a.damage(rel * 0.04); b.damage(rel * 0.04);
            double as = a.speed; a.speed = b.speed * 0.6; b.speed = as * 0.6;
            a.wobbleTimer = Math.max(a.wobbleTimer, 0.5); b.wobbleTimer = Math.max(b.wobbleTimer, 0.5);
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 10, 120, new Color(170, 130, 90), Particle.Kind.DUST, 5, 0.5);
        }
    }

    private void collideTree(Rider b, Tree t) {
        if (!b.alive) return;
        double dx = b.x - t.x, dy = b.y - t.y, d = Math.hypot(dx, dy), min = b.radius() + t.trunk;
        if (d < min && d > 1e-4) {
            b.x += dx / d * (min - d); b.y += dy / d * (min - d);
            double impact = Math.abs(b.speed);
            if (b.bumpCooldown <= 0 && impact > 50) {
                b.damage(impact * 0.05);
                b.bumpCooldown = 0.4;
                particles.burst(t.x, t.y, 12, 110, t.leaf, Particle.Kind.LEAF, 7, 1.3);
            }
            b.speed *= -0.3;
            if (impact > 160) b.spinOut(0.4);
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double t = time;
        g.drawImage(staticLayer, 0, 0, null);
        for (MudPuddle m : mud) m.draw(g, t);
        for (Tree tr : trees) tr.drawTrunk(g);
        particles.draw(g);
        List<Rider> rs = riders;
        for (Rider b : rs) b.draw(g, t);
        for (Tree tr : trees) tr.drawCanopy(g, t);
        drawLightShafts(g, t);
        drawLeaves(g);
        switch (state) {
            case MENU: drawMenu(g, t); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }

    private void drawLightShafts(Graphics2D g, double t) {
        for (int k = 0; k < 5; k++) {
            double x = 120 + k * 260 + Math.sin(t * 0.2 + k) * 30;
            int a = (int) (22 + 14 * Math.sin(t * 0.7 + k * 1.3));
            Path2D.Double beam = new Path2D.Double();
            beam.moveTo(x, 0); beam.lineTo(x + 70, 0); beam.lineTo(x + 260, H); beam.lineTo(x + 140, H);
            beam.closePath();
            g.setPaint(new GradientPaint((float) x, 0, new Color(255, 230, 160, Math.max(0, a)), (float) (x + 200), H, new Color(255, 230, 160, 0)));
            g.fill(beam);
        }
        g.setPaint(new GradientPaint(0, 0, new Color(30, 20, 10, 150), 0, 90, new Color(30, 20, 10, 0)));
        g.fillRect(0, 0, W, 90);
    }

    private void drawLeaves(Graphics2D g) {
        for (int i = 0; i < leafX.length; i++) {
            AffineTransform old = g.getTransform();
            g.translate(leafX[i], leafY[i]);
            g.rotate(leafR[i]);
            double flip = Math.abs(Math.sin(leafR[i] * 1.7));
            g.setColor(Util.alpha(leafC[i], 220));
            g.fill(new Ellipse2D.Double(-5, -2.5 * flip - 0.5, 10, 5 * flip + 1));
            g.setColor(new Color(80, 40, 10, 160));
            g.draw(new Line2D.Double(-5, 0, 5, 0));
            g.setTransform(old);
        }
    }

    private void centerText(Graphics2D g, String s, int y) {
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(30, 15, 0, 180));
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g, double t) {
        g.setColor(new Color(30, 15, 0, 150));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 66));
        shadowText(g, "DOWNHILL MOUNTAIN BIKE", 230 + (int) (Math.sin(t * 2) * 4), new Color(250, 160, 40));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "Extreme Sports Racing #4  —  Autumn Forest Switchbacks", 275, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        shadowText(g, "[1] Two Players        [2] Vs Computer", 360, new Color(255, 220, 120));
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D + SPACE boost      P2: Arrow keys + ENTER boost", 410, Color.WHITE);
        shadowText(g, "Tree roots across the trail make the bike buck and wobble — hit them fast and you spin out.", 450, new Color(240, 225, 200));
        shadowText(g, "Mud puddles bog you down and kill your grip. Brake before the hairpins.", 474, new Color(240, 225, 200));
        shadowText(g, "Trees hurt.  3 laps.  ESC quits.", 498, new Color(240, 225, 200));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 110));
        shadowText(g, countdownTimer > 3 ? "READY" : String.valueOf((int) Math.ceil(countdownTimer)), H / 2 + 30, new Color(250, 170, 40));
    }

    private void drawHud(Graphics2D g) {
        List<Rider> rs = riders;
        if (rs.size() < 2) return;
        drawRiderHud(g, rs.get(0), 14, "P1");
        drawRiderHud(g, rs.get(1), W - 234, vsAI ? "CPU" : "P2");
        Rider lead = rs.get(0).unwrappedDistance >= rs.get(1).unwrappedDistance ? rs.get(0) : rs.get(1);
        g.setColor(new Color(30, 18, 6, 180));
        g.fillRoundRect(W / 2 - 170, 8, 340, 30, 12, 12);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        g.setColor(Color.WHITE);
        centerText(g, String.format("TIME %6.1fs   LEADER: %s", raceTime, lead == rs.get(0) ? "P1" : vsAI ? "CPU" : "P2"), 29);
    }

    private void drawRiderHud(Graphics2D g, Rider b, int x, String tag) {
        int y = 8;
        g.setColor(new Color(30, 18, 6, 180));
        g.fillRoundRect(x, y, 220, 72, 12, 12);
        g.setColor(b.jersey);
        g.fillRoundRect(x, y, 8, 72, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(tag + "  LAP " + Math.min(b.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (b.finished ? "  DONE" : ""), x + 16, y + 20);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, y + 36);
        g.drawString("NOS", x + 16, y + 52);
        g.setColor(new Color(70, 50, 30));
        g.fillRect(x + 44, y + 28, 160, 9);
        g.fillRect(x + 44, y + 44, 160, 9);
        double hp = Util.clamp(b.health / 100, 0, 1);
        g.setColor(hp > 0.5 ? new Color(120, 210, 80) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect(x + 44, y + 28, (int) (160 * hp), 9);
        g.setColor(new Color(250, 190, 60));
        g.fillRect(x + 44, y + 44, (int) (160 * Util.clamp(b.boostFuel / 100, 0, 1)), 9);
        g.setFont(new Font("Monospaced", Font.BOLD, 11));
        g.setColor(b.inMud ? new Color(210, 160, 100) : b.wobbleTimer > 0 ? new Color(255, 140, 80) : new Color(220, 210, 190));
        g.drawString(b.inMud ? "STUCK IN MUD" : b.wobbleTimer > 0 ? "WOBBLING!" : String.format("MUD %3d%%", (int) (b.mudLevel * 100)), x + 16, y + 66);
    }

    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(30, 15, 0, 150));
        g.fillRect(0, 0, W, H);
        List<Rider> rs = riders;
        Rider p1 = rs.get(0), p2 = rs.get(1);
        Rider win = (p1.finished && p2.finished) ? (p1.finishTime <= p2.finishTime ? p1 : p2) : (p1.finished ? p1 : p2);
        String name = win == p1 ? "PLAYER 1" : vsAI ? "COMPUTER" : "PLAYER 2";
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 64));
        shadowText(g, "TRAIL CONQUERED!", H / 2 - 70, new Color(250, 170, 40));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, "WINNER: " + name + String.format("  (%.1fs)", win.finishTime), H / 2 - 10, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, "Press R to race again or M for menu", H / 2 + 50, new Color(255, 220, 140));
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int c = e.getKeyCode();
        keys.add(c);
        if (state == State.MENU) {
            if (c == KeyEvent.VK_1) { vsAI = false; setupRace(); }
            else if (c == KeyEvent.VK_2) { vsAI = true; setupRace(); }
        } else if (state == State.FINISHED) {
            if (c == KeyEvent.VK_R) setupRace();
            else if (c == KeyEvent.VK_M) state = State.MENU;
        }
        if (c == KeyEvent.VK_ESCAPE) System.exit(0);
    }

    @Override
    public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }

    @Override
    public void keyTyped(KeyEvent e) {}
}
