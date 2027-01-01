import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame15 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Monster Truck Smash — Extreme Sports Racing #15");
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

    static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    static double normalizeAngle(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    static Color mix(Color a, Color b, double t) {
        t = clamp(t, 0, 1);
        return new Color(
                (int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}

class InputState {
    double throttle, steer;
    boolean boost;
}

class Particle {
    enum Kind { DIRT, SMOKE, FLAME, SPARK, DEBRIS, FIREWORK }

    double x, y, vx, vy, life, maxLife, size, growth, rot, spin;
    Color color;
    Kind kind;

    Particle(double x, double y, double vx, double vy, double life, double size, double growth, Color color, Kind kind) {
        this.x = x; this.y = y; this.vx = vx; this.vy = vy;
        this.life = life; this.maxLife = life;
        this.size = size; this.growth = growth;
        this.color = color; this.kind = kind;
        this.spin = (Math.random() - 0.5) * 12;
    }

    boolean update(double dt) {
        x += vx * dt;
        y += vy * dt;
        double damp = kind == Kind.FIREWORK ? 0.985 : kind == Kind.FLAME ? 0.93 : 0.95;
        vx *= damp;
        vy *= damp;
        if (kind == Kind.FIREWORK) vy += 40 * dt;
        rot += spin * dt;
        size += growth * dt;
        life -= dt;
        return life > 0 && size > 0.2;
    }

    float alpha() { return (float) Util.clamp(life / maxLife, 0, 1); }
}

class ParticleSystem {
    private final List<Particle> particles = new ArrayList<>();
    private final Random rnd = new Random();

    synchronized void add(Particle p) {
        if (particles.size() < 2400) particles.add(p);
    }

    synchronized void update(double dt) {
        particles.removeIf(p -> !p.update(dt));
    }

    synchronized void burst(double x, double y, int count, double speed, Color c, Particle.Kind kind, double size) {
        for (int i = 0; i < count; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, sp = speed * (0.3 + rnd.nextDouble() * 0.7);
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.4 + rnd.nextDouble() * 0.7,
                    size * (0.6 + rnd.nextDouble() * 0.8), kind == Particle.Kind.SMOKE ? size : -size * 0.3, c, kind));
        }
    }

    synchronized void firework(double x, double y) {
        Color[] pal = {new Color(255, 80, 60), new Color(255, 220, 60), new Color(80, 200, 255), new Color(255, 255, 255)};
        Color c = pal[rnd.nextInt(pal.length)];
        for (int i = 0; i < 40; i++) {
            double a = Math.PI * 2 * i / 40, sp = 120 + rnd.nextDouble() * 80;
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.9 + rnd.nextDouble() * 0.4, 4, -2, c, Particle.Kind.FIREWORK));
        }
    }

    synchronized void draw(Graphics2D g) {
        Composite old = g.getComposite();
        for (Particle p : particles) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha() * (p.kind == Particle.Kind.SMOKE ? 0.5f : 1f)));
            g.setColor(p.color);
            double s = Math.max(0.5, p.size);
            if (p.kind == Particle.Kind.DEBRIS) {
                AffineTransform t = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(p.rot);
                g.fill(new Rectangle2D.Double(-s / 2, -s / 4, s, s / 2));
                g.setTransform(t);
            } else if (p.kind == Particle.Kind.FLAME) {
                g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
                g.setColor(new Color(255, 250, 200, (int) (180 * p.alpha())));
                g.fill(new Ellipse2D.Double(p.x - s / 5, p.y - s / 5, s / 2.5, s / 2.5));
            } else {
                g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
            }
        }
        g.setComposite(old);
    }
}

class Track {
    final List<Point2D.Double> centerline = new ArrayList<>();
    final List<Point2D.Double> normals = new ArrayList<>();
    double[] cumulativeLength;
    double totalLength;
    final double trackWidth, halfWidth, cx, cy, straightHalf, radius;
    double outSign = 1;

    Track(double cx, double cy, double straightHalf, double radius, double trackWidth, int samples) {
        this.cx = cx; this.cy = cy; this.straightHalf = straightHalf; this.radius = radius;
        this.trackWidth = trackWidth;
        this.halfWidth = trackWidth / 2;
        List<Point2D.Double> raw = new ArrayList<>();
        int seg = 400;
        for (int i = 0; i < seg; i++) raw.add(new Point2D.Double(cx - straightHalf + 2 * straightHalf * i / seg, cy + radius));
        for (int i = 0; i < seg; i++) {
            double a = Math.PI / 2 - Math.PI * i / seg;
            raw.add(new Point2D.Double(cx + straightHalf + Math.cos(a) * radius, cy + Math.sin(a) * radius));
        }
        for (int i = 0; i < seg; i++) raw.add(new Point2D.Double(cx + straightHalf - 2 * straightHalf * i / seg, cy - radius));
        for (int i = 0; i < seg; i++) {
            double a = -Math.PI / 2 - Math.PI * i / seg;
            raw.add(new Point2D.Double(cx - straightHalf + Math.cos(a) * radius, cy + Math.sin(a) * radius));
        }
        int shift = seg / 3;
        List<Point2D.Double> rot = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) rot.add(raw.get((i + shift) % raw.size()));
        centerline.addAll(resample(rot, samples));
        int n = centerline.size();
        cumulativeLength = new double[n];
        for (int i = 1; i < n; i++) cumulativeLength[i] = cumulativeLength[i - 1] + centerline.get(i - 1).distance(centerline.get(i));
        totalLength = cumulativeLength[n - 1] + centerline.get(n - 1).distance(centerline.get(0));
        for (int i = 0; i < n; i++) {
            Point2D.Double prev = centerline.get((i - 1 + n) % n), next = centerline.get((i + 1) % n);
            double tx = next.x - prev.x, ty = next.y - prev.y, len = Math.max(1e-6, Math.hypot(tx, ty));
            normals.add(new Point2D.Double(-ty / len, tx / len));
        }
        Point2D.Double p = centerline.get(0), nr = normals.get(0);
        outSign = Point2D.distance(p.x + nr.x * 5, p.y + nr.y * 5, cx, cy) > Point2D.distance(p.x, p.y, cx, cy) ? 1 : -1;
    }

    static List<Point2D.Double> resample(List<Point2D.Double> pts, int count) {
        int m = pts.size();
        double[] cum = new double[m + 1];
        for (int i = 0; i < m; i++) cum[i + 1] = cum[i] + pts.get(i).distance(pts.get((i + 1) % m));
        double total = cum[m];
        List<Point2D.Double> out = new ArrayList<>();
        int s = 0;
        for (int k = 0; k < count; k++) {
            double target = total * k / count;
            while (s < m - 1 && cum[s + 1] < target) s++;
            Point2D.Double a = pts.get(s), b = pts.get((s + 1) % m);
            double t = (target - cum[s]) / Math.max(1e-9, cum[s + 1] - cum[s]);
            out.add(new Point2D.Double(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t));
        }
        return out;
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

    double progress(double x, double y) { return cumulativeLength[nearestIndex(x, y)]; }

    double distanceFromCenterline(double x, double y) { return centerline.get(nearestIndex(x, y)).distance(x, y); }

    double lateralOffset(int idx, double x, double y) {
        Point2D.Double p = centerline.get(idx), nr = normals.get(idx);
        return (x - p.x) * nr.x + (y - p.y) * nr.y;
    }

    Point2D.Double pointAtOffset(int index, double offset) {
        int n = centerline.size();
        index = ((index % n) + n) % n;
        Point2D.Double p = centerline.get(index), nr = normals.get(index);
        return new Point2D.Double(p.x + nr.x * offset, p.y + nr.y * offset);
    }

    double tangentAngle(int idx) {
        int n = normals.size();
        Point2D.Double nr = normals.get(((idx % n) + n) % n);
        return Math.atan2(-nr.x, nr.y);
    }

    boolean onStraight(int idx) {
        Point2D.Double p = centerline.get(((idx % centerline.size()) + centerline.size()) % centerline.size());
        return Math.abs(p.x - cx) < straightHalf - 20;
    }

    Point2D.Double startPosition(double lane) { return pointAtOffset(4, lane); }

    double startAngle() { return tangentAngle(0); }

    Path2D.Double offsetPath(double offset) {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < centerline.size(); i++) {
            Point2D.Double q = pointAtOffset(i, offset);
            if (i == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
        }
        p.closePath();
        return p;
    }
}

class JunkCar {
    final double x, y, angle;
    final Color paint;
    double crush, respawn;
    boolean crushed;

    JunkCar(double x, double y, double angle, Color paint) {
        this.x = x; this.y = y; this.angle = angle; this.paint = paint;
    }

    void update(double dt) {
        if (crushed) {
            crush = Math.min(1, crush + dt * 4);
            respawn -= dt;
            if (respawn <= 0) { crushed = false; }
        } else {
            crush = Math.max(0, crush - dt * 1.5);
        }
    }

    void draw(Graphics2D g) {
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(angle);
        double flat = crush;
        double len = 30 + flat * 6, wid = 16 + flat * 5;
        g.setColor(new Color(0, 0, 0, 80));
        g.fill(new RoundRectangle2D.Double(-len / 2 + 3, -wid / 2 + 3, len, wid, 6, 6));
        g.setColor(Util.mix(paint, new Color(80, 70, 60), flat * 0.6));
        g.fill(new RoundRectangle2D.Double(-len / 2, -wid / 2, len, wid, 6 - flat * 4, 6 - flat * 4));
        if (flat < 0.5) {
            g.setColor(new Color(120, 170, 200, (int) (200 * (1 - flat * 2))));
            g.fill(new RoundRectangle2D.Double(-6, -wid / 2 + 2, 14, wid - 4, 4, 4));
            g.setColor(paint.darker());
            g.fill(new Rectangle2D.Double(-3, -wid / 2 + 2, 3, wid - 4));
        } else {
            g.setColor(new Color(40, 34, 30, 160));
            for (int k = -2; k <= 2; k++) g.draw(new Line2D.Double(k * 6 - 3, -wid / 2, k * 6 + 3, wid / 2));
            g.setColor(new Color(200, 220, 230, 160));
            g.fill(new Ellipse2D.Double(-8, -3, 3, 3));
            g.fill(new Ellipse2D.Double(5, 2, 2, 2));
        }
        g.setColor(new Color(110, 60, 40));
        g.fill(new Ellipse2D.Double(len / 2 - 6, -wid / 2 + 1, 3, 3));
        g.setColor(new Color(20, 20, 20));
        g.draw(new RoundRectangle2D.Double(-len / 2, -wid / 2, len, wid, 6, 6));
        g.setTransform(old);
    }
}

class Truck {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 60;
    boolean boosting, alive = true, finished, justLapped;
    double respawnTimer, spinTimer, finishTime = -1;
    int lap, crushes;
    double lastArcLen, unwrappedDistance;
    double bounce, bounceVel, pitch, wheelRot, crushFlash;
    final Color body, trim;
    final String label;
    final ParticleSystem particles;
    private double dirtTimer;

    static final double MAX_SPEED = 360, MAX_REVERSE = -140, ACCEL = 240, BRAKE = 480;
    static final double FRICTION = 130, TURN_RATE = 2.4, GRIP = 5.5, BOOST_MULT = 1.5, RADIUS = 20;

    Truck(double x, double y, double angle, Color body, Color trim, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.body = body; this.trim = trim; this.label = label; this.particles = ps;
    }

    void update(double dt, InputState in, Track track) {
        justLapped = false;
        crushFlash = Math.max(0, crushFlash - dt * 2);
        bounceVel += (-bounce * 70 - bounceVel * 5.5) * dt;
        bounce += bounceVel * dt;
        pitch += ((-bounceVel * 0.004) - pitch) * Math.min(1, dt * 8);
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        int idx = track.nearestIndex(x, y);
        double off = track.lateralOffset(idx, x, y) * track.outSign;
        boolean onTrack = Math.abs(off) < track.halfWidth;
        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 5 * dt;
            speed *= 0.97;
        } else {
            applyControls(dt, in, onTrack);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = Math.max(2.4, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 2.5);
        if (bounce > 4) grip *= 0.4;
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        wheelRot += speed * dt * 0.08;

        idx = track.nearestIndex(x, y);
        stadiumWall(track, idx);

        double s = track.cumulativeLength[idx];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;

        if (boosting) boostFuel = Math.max(0, boostFuel - 36 * dt);
        else boostFuel = Math.min(100, boostFuel + 3.5 * dt);
        emit(dt, onTrack);
    }

    private void applyControls(double dt, InputState in, boolean onTrack) {
        boosting = in.boost && boostFuel > 3 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1) * (onTrack ? 1 : 0.65);
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.6) * dt;
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        if (speed > top) speed = Math.max(top, speed - 260 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }

    private void stadiumWall(Track track, int idx) {
        double off = track.lateralOffset(idx, x, y) * track.outSign;
        double lim = track.halfWidth + 16;
        if (off <= lim) return;
        Point2D.Double nr = track.normals.get(idx);
        double ox = nr.x * track.outSign, oy = nr.y * track.outSign;
        x -= ox * (off - lim);
        y -= oy * (off - lim);
        double vn = vx * ox + vy * oy;
        if (vn > 0) {
            vx -= 1.6 * vn * ox;
            vy -= 1.6 * vn * oy;
            speed *= 0.75;
            if (vn > 120) damage((vn - 120) * 0.08);
            bounceVel -= vn * 0.15;
            particles.burst(x + ox * RADIUS, y + oy * RADIUS, 8, 140, new Color(255, 220, 120), Particle.Kind.SPARK, 3);
        }
    }

    void crush(JunkCar j) {
        boostFuel = Math.min(100, boostFuel + 30);
        crushes++;
        crushFlash = 1;
        bounceVel += 210 + Math.abs(speed) * 0.25;
        speed *= 0.86;
        angle += (Math.random() - 0.5) * 0.22;
        damage(1.5);
    }

    private void emit(double dt, boolean onTrack) {
        dirtTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (spd < 30 || dirtTimer > 0) return;
        dirtTimer = 0.05;
        for (int side = -1; side <= 1; side += 2) {
            double rx = x - Math.cos(angle) * 18 + Math.cos(angle + Math.PI / 2) * side * 15;
            double ry = y - Math.sin(angle) * 18 + Math.sin(angle + Math.PI / 2) * side * 15;
            particles.add(new Particle(rx, ry, -vx * 0.25 + (Math.random() - 0.5) * 60, -vy * 0.25 + (Math.random() - 0.5) * 60,
                    0.5 + Math.random() * 0.4, 4 + Math.random() * 4, onTrack ? 6 : 12, new Color(110, 76, 46), Particle.Kind.DIRT));
        }
        if (boosting) {
            double ex = x - Math.cos(angle) * 6 + Math.cos(angle + Math.PI / 2) * 12;
            double ey = y - Math.sin(angle) * 6 + Math.sin(angle + Math.PI / 2) * 12;
            particles.add(new Particle(ex, ey, -vx * 0.2 + (Math.random() - 0.5) * 30, -vy * 0.2 + (Math.random() - 0.5) * 30, 0.35, 10, -12, new Color(255, 120, 30), Particle.Kind.FLAME));
            particles.add(new Particle(ex, ey, -vx * 0.1, -vy * 0.1, 0.8, 8, 20, new Color(60, 60, 60), Particle.Kind.SMOKE));
        }
    }

    void damage(double amt) {
        if (!alive) return;
        health -= amt;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.4;
            particles.burst(x, y, 30, 220, new Color(255, 140, 40), Particle.Kind.FLAME, 12);
            particles.burst(x, y, 20, 120, new Color(50, 50, 50), Particle.Kind.SMOKE, 14);
            particles.burst(x, y, 14, 200, body, Particle.Kind.DEBRIS, 8);
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = vx = vy = 0;
        spinTimer = 0;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.tangentAngle(idx);
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    void draw(Graphics2D g, double time) {
        if (!alive) return;
        double lift = Math.max(0, bounce);
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(angle);
        g.setColor(new Color(0, 0, 0, (int) Util.clamp(90 - lift * 3, 30, 90)));
        g.fill(new RoundRectangle2D.Double(-30 + lift * 0.4, -24 + lift * 0.6, 60, 48, 18, 18));
        if (boosting) {
            g.setColor(new Color(255, 160, 40, 190));
            g.fill(new Ellipse2D.Double(-14, 16, 14, 10));
        }
        double compF = Util.clamp(-bounce * 0.4, -3, 3);
        drawWheel(g, -16, -17, compF);
        drawWheel(g, -16, 17, compF);
        drawWheel(g, 17, -17, compF);
        drawWheel(g, 17, 17, compF);
        g.setColor(new Color(60, 60, 66));
        g.setStroke(new BasicStroke(2.5f));
        g.draw(new Line2D.Double(-16, -11, -16, 11));
        g.draw(new Line2D.Double(17, -11, 17, 11));
        for (int sx : new int[]{-16, 17}) for (int sy : new int[]{-1, 1}) {
            double sl = 6 + Util.clamp(bounce * 0.5, -3, 4);
            g.setColor(new Color(230, 200, 40));
            g.draw(new Line2D.Double(sx, sy * 6, sx + 3, sy * (6 + sl)));
        }
        g.setStroke(new BasicStroke(1f));
        double sc = 1 + lift * 0.012;
        g.translate(pitch * 40, -lift * 0.5);
        g.scale(sc, sc);
        g.setPaint(new GradientPaint(0, -13, body.brighter(), 0, 13, body.darker()));
        g.fill(new RoundRectangle2D.Double(-24, -13, 48, 26, 10, 10));
        g.setColor(trim);
        Path2D.Double flame = new Path2D.Double();
        flame.moveTo(24, -10);
        flame.lineTo(8, -10);
        flame.lineTo(12, -5);
        flame.lineTo(2, -3);
        flame.lineTo(10, 0);
        flame.lineTo(2, 3);
        flame.lineTo(12, 5);
        flame.lineTo(8, 10);
        flame.lineTo(24, 10);
        flame.closePath();
        g.fill(flame);
        g.setColor(new Color(30, 30, 40));
        g.fill(new RoundRectangle2D.Double(-8, -10, 14, 20, 6, 6));
        g.setColor(new Color(120, 190, 230, 200));
        g.fill(new RoundRectangle2D.Double(2, -9, 5, 18, 3, 3));
        g.setColor(new Color(200, 200, 210));
        g.fill(new Rectangle2D.Double(-22, -12, 3, 24));
        g.setColor(new Color(255, 245, 190));
        for (int k = -1; k <= 1; k++) g.fill(new Ellipse2D.Double(-5 + k * 4, -13, 2.5, 2.5));
        g.setColor(new Color(20, 20, 20));
        g.draw(new RoundRectangle2D.Double(-24, -13, 48, 26, 10, 10));
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 10));
        g.drawString(label, -20, 4);
        g.setTransform(old);
        if (crushFlash > 0) {
            g.setColor(new Color(255, 230, 80, (int) (200 * crushFlash)));
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            g.drawString("CRUSH! +BOOST", (int) x - 48, (int) (y - 40 - (1 - crushFlash) * 20));
        }
        double hp = Util.clamp(health / 100, 0, 1);
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRect((int) x - 20, (int) y - 36, 40, 5);
        g.setColor(Util.mix(new Color(230, 40, 30), new Color(110, 220, 70), hp));
        g.fillRect((int) x - 20, (int) y - 36, (int) (40 * hp), 5);
    }

    private void drawWheel(Graphics2D g, double cx, double cy, double comp) {
        double w = 18, h = 11;
        g.setColor(new Color(18, 18, 20));
        g.fill(new RoundRectangle2D.Double(cx - w / 2, cy - h / 2 + comp * 0.3, w, h, 7, 7));
        g.setColor(new Color(70, 70, 74));
        double ph = (wheelRot % 4 + 4) % 4;
        for (double k = -w / 2 + ph; k < w / 2; k += 4) {
            g.draw(new Line2D.Double(cx + k, cy - h / 2 + comp * 0.3, cx + k + 1.5, cy + h / 2 + comp * 0.3));
        }
        g.setColor(new Color(170, 170, 180));
        g.fill(new Ellipse2D.Double(cx - 2.5, cy - 2.5 + comp * 0.3, 5, 5));
    }
}

class AIDriver {
    private final Truck truck;
    private final Track track;
    private double boostCooldown, stuckTime, reverseTime;

    AIDriver(Truck truck, Track track) { this.truck = truck; this.track = track; }

    InputState think(double dt, List<JunkCar> junk) {
        InputState in = new InputState();
        int n = track.centerline.size();
        int idx = track.nearestIndex(truck.x, truck.y);
        Point2D.Double target = track.centerline.get((idx + 18) % n);
        double tx = target.x, ty = target.y;
        JunkCar best = null;
        double bestD = 160;
        for (JunkCar j : junk) {
            if (j.crushed) continue;
            double d = Math.hypot(j.x - truck.x, j.y - truck.y);
            double a = Math.abs(Util.normalizeAngle(Math.atan2(j.y - truck.y, j.x - truck.x) - truck.angle));
            if (d < bestD && a < 0.6) { bestD = d; best = j; }
        }
        if (best != null && truck.boostFuel < 70) { tx = best.x; ty = best.y; }
        double desired = Math.atan2(ty - truck.y, tx - truck.x);
        double diff = Util.normalizeAngle(desired - truck.angle);
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double bend = Math.abs(Util.normalizeAngle(track.tangentAngle(idx + 50) - track.tangentAngle(idx)));
        if (Math.abs(diff) > 1.6) in.throttle = 0.4;
        else if (bend > 0.6 && truck.speed > 320) in.throttle = 0;
        else in.throttle = 1;
        boostCooldown -= dt;
        if (bend < 0.3 && Math.abs(diff) < 0.25 && truck.boostFuel > 30 && boostCooldown <= 0) boostCooldown = 1.4;
        in.boost = boostCooldown > 0.4;
        if (Math.abs(truck.speed) < 15 && truck.spinTimer <= 0 && truck.alive) stuckTime += dt; else stuckTime = 0;
        if (stuckTime > 1.5) { reverseTime = 0.8; stuckTime = 0; }
        if (reverseTime > 0) {
            reverseTime -= dt;
            in.throttle = -1;
            in.steer = -in.steer;
            in.boost = false;
        }
        return in;
    }
}

class PyroCannon {
    final double x, y, phase;
    double fire;
    PyroCannon(double x, double y, double phase) { this.x = x; this.y = y; this.phase = phase; }
}

class GamePanel extends JPanel implements Runnable, KeyListener {
    static final int W = 1280, H = 720;
    static final int TOTAL_LAPS = 3;

    enum State { MENU, COUNTDOWN, RACING, FINISHED }

    private final Object lock = new Object();
    State state = State.MENU;
    private boolean vsAI = true;
    private volatile boolean running = true;
    private final Set<Integer> keys = ConcurrentHashMap.newKeySet();

    Track track;
    final List<Truck> trucks = new ArrayList<>();
    private final List<JunkCar> junk = new ArrayList<>();
    private final List<PyroCannon> cannons = new ArrayList<>();
    private final List<double[]> crowd = new ArrayList<>();
    private ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private BufferedImage staticLayer;
    private final BufferedImage frame = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private double countdown, raceTime, time, firstFinish = -1, shake, excitement;
    private final Random rnd = new Random(15);
    private static final double STAGE_R = 62;

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        buildWorld();
    }

    private void buildWorld() {
        track = new Track(640, 425, 300, 188, 104, 720);
        int n = track.centerline.size();
        Color[] paints = {new Color(150, 40, 40), new Color(40, 90, 150), new Color(70, 120, 60), new Color(170, 140, 50),
                new Color(120, 120, 130), new Color(140, 80, 140)};
        for (int i = 0; i < n; i += 4) {
            if (!track.onStraight(i)) continue;
            int rowSlot = (int) Math.round(track.cumulativeLength[i] / 95.0);
            if (Math.abs(track.cumulativeLength[i] - rowSlot * 95.0) > 3) continue;
            if (track.cumulativeLength[i] < 120 || track.totalLength - track.cumulativeLength[i] < 60) continue;
            double ta = track.tangentAngle(i);
            for (int k = -1; k <= 1; k++) {
                Point2D.Double p = track.pointAtOffset(i, k * 19);
                junk.add(new JunkCar(p.x, p.y, ta + Math.PI / 2 + (rnd.nextDouble() - 0.5) * 0.2, paints[rnd.nextInt(paints.length)]));
            }
        }
        double[][] cpos = {{340, 300}, {940, 300}, {340, 550}, {940, 550}, {640, 335}, {640, 515}};
        for (int i = 0; i < cpos.length; i++) cannons.add(new PyroCannon(cpos[i][0], cpos[i][1], i * 1.3));
        Path2D.Double outerLimit = track.offsetPath(track.outSign * (track.halfWidth + 40));
        for (int y = 6; y < H; y += 9) {
            for (int x = 6; x < W; x += 9) {
                if (outerLimit.contains(x, y)) continue;
                if (y < 92 && x > 200 && x < 1080) continue;
                double jx = x + (rnd.nextDouble() - 0.5) * 4, jy = y + (rnd.nextDouble() - 0.5) * 4;
                crowd.add(new double[]{jx, jy, rnd.nextDouble() * 6, rnd.nextInt(8)});
            }
        }
        staticLayer = renderStatic();
    }

    private BufferedImage renderStatic() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(22, 20, 30));
        g.fillRect(0, 0, W, H);
        for (int k = 12; k >= 0; k--) {
            g.setColor(k % 2 == 0 ? new Color(48, 44, 60) : new Color(38, 34, 50));
            g.setStroke(new BasicStroke(26f));
            g.draw(track.offsetPath(track.outSign * (track.halfWidth + 52 + k * 24)));
        }
        g.setStroke(new BasicStroke(1f));
        Area floor = new Area(track.offsetPath(track.outSign * (track.halfWidth + 30)));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(640, 425), 620f, new float[]{0f, 1f},
                new Color[]{new Color(132, 92, 58), new Color(92, 62, 40)}));
        g.fill(floor);
        Random r = new Random(3);
        for (int i = 0; i < 900; i++) {
            double x = r.nextDouble() * W, y = r.nextDouble() * H;
            if (!floor.contains(x, y)) continue;
            g.setColor(new Color(70 + r.nextInt(50), 48 + r.nextInt(30), 30 + r.nextInt(20), 90));
            g.fill(new Ellipse2D.Double(x, y, 2 + r.nextDouble() * 5, 2 + r.nextDouble() * 3));
        }
        g.setStroke(new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(110, 74, 46, 200));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[]{20f, 14f}, 0f));
        g.setColor(new Color(255, 255, 255, 60));
        g.draw(track.offsetPath(track.halfWidth));
        g.draw(track.offsetPath(-track.halfWidth));
        int n = track.centerline.size();
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i < n; i++) {
            if (!track.onStraight(i) || !track.onStraight(i + 1)) continue;
            Point2D.Double a = track.pointAtOffset(i, -34), b = track.pointAtOffset(i + 1, -34);
            Point2D.Double c = track.pointAtOffset(i + 1, 34), d = track.pointAtOffset(i, 34);
            Path2D.Double q = new Path2D.Double();
            q.moveTo(a.x, a.y); q.lineTo(b.x, b.y); q.lineTo(c.x, c.y); q.lineTo(d.x, d.y); q.closePath();
            g.setColor((i / 6) % 2 == 0 ? new Color(150, 110, 40, 60) : new Color(120, 80, 30, 60));
            g.fill(q);
            if (i % 10 == 0) {
                g.setColor(new Color(255, 200, 40, 160));
                g.fill(new Ellipse2D.Double(a.x - 2, a.y - 2, 4, 4));
                g.fill(new Ellipse2D.Double(d.x - 2, d.y - 2, 4, 4));
            }
        }
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        for (double yy : new double[]{track.cy - track.radius, track.cy + track.radius}) {
            g.setColor(new Color(255, 210, 60, 110));
            g.drawString("CRUSH LANE", (int) track.cx - 44, (int) yy + 5);
        }
        g.setStroke(new BasicStroke(9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(180, 180, 190));
        g.draw(track.offsetPath(track.outSign * (track.halfWidth + 30)));
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[]{30f, 30f}, 0f));
        g.setColor(new Color(220, 40, 40));
        g.draw(track.offsetPath(track.outSign * (track.halfWidth + 30)));
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(70, 50, 34));
        g.fill(new Ellipse2D.Double(640 - 230, 425 - 80, 460, 160));
        g.setColor(new Color(90, 64, 42));
        g.fill(new Ellipse2D.Double(640 - 210, 425 - 66, 420, 132));
        g.setColor(new Color(40, 40, 48));
        g.fill(new Ellipse2D.Double(640 - STAGE_R, 425 - STAGE_R, STAGE_R * 2, STAGE_R * 2));
        g.setColor(new Color(220, 40, 40));
        g.setStroke(new BasicStroke(4f));
        g.draw(new Ellipse2D.Double(640 - STAGE_R + 4, 425 - STAGE_R + 4, STAGE_R * 2 - 8, STAGE_R * 2 - 8));
        g.setStroke(new BasicStroke(1f));
        g.setFont(new Font("SansSerif", Font.BOLD, 18));
        g.setColor(new Color(255, 210, 60));
        g.drawString("SMASH", 610, 431);
        Point2D.Double nr = track.normals.get(0);
        double tx = nr.y, ty = -nr.x;
        for (int i = 0; i < 12; i++) for (int row = 0; row < 2; row++) {
            Point2D.Double p = track.pointAtOffset(0, -track.halfWidth + (i + 0.5) * track.trackWidth / 12);
            g.setColor((i + row) % 2 == 0 ? Color.WHITE : Color.BLACK);
            g.fill(new Rectangle2D.Double(p.x + tx * row * 8.6 - 4.3, p.y + ty * row * 8.6 - 4.3, 8.6, 8.6));
        }
        g.dispose();
        return img;
    }

    private void setupRace() {
        trucks.clear();
        particles = new ParticleSystem();
        for (JunkCar j : junk) { j.crushed = false; j.crush = 0; }
        double ang = track.startAngle();
        Point2D.Double p1 = track.startPosition(-25), p2 = track.startPosition(25);
        Truck t1 = new Truck(p1.x, p1.y, ang, new Color(40, 160, 60), new Color(255, 220, 40), "1", particles);
        Truck t2 = new Truck(p2.x, p2.y, ang, new Color(150, 30, 160), new Color(255, 110, 30), vsAI ? "AI" : "2", particles);
        t1.lastArcLen = track.progress(t1.x, t1.y);
        t2.lastArcLen = track.progress(t2.x, t2.y);
        trucks.add(t1);
        trucks.add(t2);
        ai = vsAI ? new AIDriver(t2, track) : null;
        countdown = 3.999;
        raceTime = 0;
        firstFinish = -1;
        state = State.COUNTDOWN;
    }

    public void start() {
        Thread t = new Thread(this, "monster-loop");
        t.setDaemon(true);
        t.start();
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
        shake = Math.max(0, shake - dt * 3);
        excitement = Math.max(0, excitement - dt * 0.4);
        for (JunkCar j : junk) j.update(dt);
        for (PyroCannon c : cannons) {
            double cyc = (time + c.phase) % 7.0;
            c.fire = cyc < 1.2 ? Math.sin(cyc / 1.2 * Math.PI) : 0;
            if (c.fire > 0.05 && rnd.nextDouble() < 0.9) {
                for (int k = 0; k < 2; k++) {
                    double a = -Math.PI / 2 + (rnd.nextDouble() - 0.5) * 0.5;
                    double sp = 140 + rnd.nextDouble() * 160 * c.fire;
                    particles.add(new Particle(c.x, c.y, Math.cos(a) * sp, Math.sin(a) * sp, 0.4 + rnd.nextDouble() * 0.3,
                            10 + rnd.nextDouble() * 10, -8, rnd.nextBoolean() ? new Color(255, 140, 30) : new Color(255, 200, 60), Particle.Kind.FLAME));
                }
            }
        }
        switch (state) {
            case COUNTDOWN:
                countdown -= dt;
                if (countdown <= 0) state = State.RACING;
                break;
            case RACING:
                updateRace(dt);
                break;
            case FINISHED:
                if (rnd.nextDouble() < 0.05) particles.firework(200 + rnd.nextDouble() * 880, 150 + rnd.nextDouble() * 400);
                break;
            default:
                break;
        }
        particles.update(dt);
    }

    private void updateRace(double dt) {
        raceTime += dt;
        Truck a = trucks.get(0), b = trucks.get(1);
        InputState i1 = new InputState();
        i1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        i1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        i1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState i2;
        if (vsAI) {
            i2 = ai.think(dt, junk);
        } else {
            i2 = new InputState();
            i2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            i2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            i2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        if (!a.finished) a.update(dt, i1, track); else coast(a);
        if (!b.finished) b.update(dt, i2, track); else coast(b);
        collide(a, b);
        for (Truck t : trucks) {
            stage(t);
            for (JunkCar j : junk) {
                if (j.crushed || !t.alive) continue;
                if (Math.hypot(t.x - j.x, t.y - j.y) < Truck.RADIUS + 8) {
                    j.crushed = true;
                    j.respawn = 9;
                    t.crush(j);
                    shake = Math.min(1, shake + 0.5);
                    excitement = Math.min(1, excitement + 0.35);
                    particles.burst(j.x, j.y, 14, 180, j.paint, Particle.Kind.DEBRIS, 6);
                    particles.burst(j.x, j.y, 10, 160, new Color(190, 230, 255), Particle.Kind.SPARK, 3);
                    particles.burst(j.x, j.y, 6, 60, new Color(70, 70, 70), Particle.Kind.SMOKE, 12);
                }
            }
            if (t.justLapped) {
                excitement = 1;
                for (int k = 0; k < 4; k++) particles.firework(300 + k * 230, 140 + rnd.nextDouble() * 60);
            }
            if (!t.finished && t.lap >= TOTAL_LAPS) {
                t.finished = true;
                t.finishTime = raceTime;
                if (firstFinish < 0) firstFinish = raceTime;
            }
        }
        if ((a.finished && b.finished) || (firstFinish > 0 && raceTime - firstFinish > 10)) state = State.FINISHED;
    }

    private void coast(Truck t) {
        t.speed *= 0.96;
        t.vx *= 0.96;
        t.vy *= 0.96;
        t.boosting = false;
    }

    private void stage(Truck t) {
        if (!t.alive) return;
        double dx = t.x - 640, dy = t.y - 425, d = Math.hypot(dx, dy), min = Truck.RADIUS + STAGE_R;
        if (d >= min || d < 1e-4) return;
        t.x += dx / d * (min - d + 0.5);
        t.y += dy / d * (min - d + 0.5);
        double vn = (t.vx * dx + t.vy * dy) / d;
        if (vn < 0) {
            t.vx -= 1.5 * vn * dx / d;
            t.vy -= 1.5 * vn * dy / d;
            t.speed *= 0.6;
            t.damage(-vn * 0.06);
        }
    }

    private void collide(Truck a, Truck b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = Truck.RADIUS * 2;
        if (d >= min || d < 1e-4) return;
        double nx = dx / d, ny = dy / d, ov = (min - d) / 2 + 0.25;
        a.x -= nx * ov; a.y -= ny * ov;
        b.x += nx * ov; b.y += ny * ov;
        double vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
        if (vn >= 0) return;
        double j = -vn * 0.9 / 2;
        a.vx -= nx * j; a.vy -= ny * j;
        b.vx += nx * j; b.vy += ny * j;
        double dmg = Math.max(0, -vn - 50) * 0.06;
        a.damage(dmg);
        b.damage(dmg);
        a.speed *= 0.92;
        b.speed *= 0.92;
        a.bounceVel += -vn * 0.3;
        b.bounceVel += -vn * 0.3;
        if (-vn > 170) { a.spinOut(0.35); b.spinOut(0.35); }
        shake = Math.min(1, shake + 0.3);
        particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 12, 170, new Color(255, 220, 120), Particle.Kind.SPARK, 3);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        synchronized (lock) {
            Graphics2D g = frame.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            render(g);
            g.dispose();
        }
        g0.drawImage(frame, 0, 0, null);
    }

    private void render(Graphics2D g) {
        AffineTransform base = g.getTransform();
        if (shake > 0) g.translate((rnd.nextDouble() - 0.5) * 12 * shake, (rnd.nextDouble() - 0.5) * 12 * shake);
        g.drawImage(staticLayer, 0, 0, null);
        drawCrowd(g);
        for (JunkCar j : junk) j.draw(g);
        drawCannons(g);
        particles.draw(g);
        for (Truck t : trucks) t.draw(g, time);
        drawSpotlights(g);
        g.setTransform(base);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }

    private void drawCrowd(Graphics2D g) {
        Color[] shirts = {new Color(220, 50, 50), new Color(240, 200, 60), new Color(60, 140, 230), new Color(240, 240, 240),
                new Color(60, 200, 90), new Color(240, 120, 40), new Color(160, 80, 200), new Color(30, 30, 30)};
        double jump = 1.2 + excitement * 3.5;
        for (double[] c : crowd) {
            double hop = Math.max(0, Math.sin(time * (6 + excitement * 6) + c[2])) * jump;
            g.setColor(shirts[(int) c[3]]);
            g.fill(new Ellipse2D.Double(c[0] - 3, c[1] - 3 - hop, 6, 6));
            g.setColor(new Color(230, 190, 150));
            g.fill(new Ellipse2D.Double(c[0] - 1.5, c[1] - 2 - hop, 3, 3));
        }
        for (int k = 0; k < 6 + (int) (excitement * 20); k++) {
            double[] c = crowd.get(rnd.nextInt(crowd.size()));
            g.setColor(new Color(255, 255, 255, 220));
            g.fill(new Ellipse2D.Double(c[0] - 3, c[1] - 3, 6, 6));
            g.setColor(new Color(255, 255, 255, 70));
            g.fill(new Ellipse2D.Double(c[0] - 9, c[1] - 9, 18, 18));
        }
    }

    private void drawCannons(Graphics2D g) {
        for (PyroCannon c : cannons) {
            g.setColor(new Color(50, 50, 56));
            g.fill(new RoundRectangle2D.Double(c.x - 9, c.y - 9, 18, 18, 5, 5));
            g.setColor(c.fire > 0.05 ? new Color(255, 200, 80) : new Color(90, 30, 20));
            g.fill(new Ellipse2D.Double(c.x - 5, c.y - 5, 10, 10));
            if (c.fire > 0.05) {
                float r = (float) (60 + 60 * c.fire);
                g.setPaint(new RadialGradientPaint(new Point2D.Double(c.x, c.y - 30), r, new float[]{0f, 1f},
                        new Color[]{new Color(255, 160, 50, (int) (110 * c.fire)), new Color(255, 120, 40, 0)}));
                g.fill(new Ellipse2D.Double(c.x - r, c.y - 30 - r, r * 2, r * 2));
            }
        }
    }

    private void drawSpotlights(Graphics2D g) {
        double[][] origins = {{0, 0}, {W, 0}, {0, H}, {W, H}};
        for (int i = 0; i < origins.length; i++) {
            double a = Math.atan2(425 - origins[i][1], 640 - origins[i][0]) + Math.sin(time * 0.6 + i * 1.7) * 0.35;
            double len = 900, spread = 0.07;
            Path2D.Double beam = new Path2D.Double();
            beam.moveTo(origins[i][0], origins[i][1]);
            beam.lineTo(origins[i][0] + Math.cos(a - spread) * len, origins[i][1] + Math.sin(a - spread) * len);
            beam.lineTo(origins[i][0] + Math.cos(a + spread) * len, origins[i][1] + Math.sin(a + spread) * len);
            beam.closePath();
            g.setPaint(new GradientPaint((float) origins[i][0], (float) origins[i][1], new Color(255, 250, 220, 60),
                    (float) (origins[i][0] + Math.cos(a) * len), (float) (origins[i][1] + Math.sin(a) * len), new Color(255, 250, 220, 0)));
            g.fill(beam);
        }
    }

    private void centerText(Graphics2D g, String s, int y, Color c) {
        FontMetrics fm = g.getFontMetrics();
        int x = (W - fm.stringWidth(s)) / 2;
        g.setColor(new Color(0, 0, 0, 180));
        g.drawString(s, x + 3, y + 3);
        g.setColor(c);
        g.drawString(s, x, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(10, 5, 20, 160));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("Impact", Font.BOLD, 76));
        double pulse = 0.5 + 0.5 * Math.sin(time * 3);
        centerText(g, "MONSTER TRUCK SMASH", 210, Util.mix(new Color(255, 120, 30), new Color(255, 230, 60), pulse));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        centerText(g, "Extreme Sports Racing #15  ·  Stadium Pyro Night Edition", 254, new Color(255, 200, 160));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        centerText(g, "[1] Two Players        [2] vs Computer", 345, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        centerText(g, "P1: W A S D + SPACE nitro     P2: Arrows + ENTER nitro", 400, new Color(230, 220, 255));
        centerText(g, "Nitro barely recharges by itself: CRUSH junk cars in the crush lanes to refill it.", 446, new Color(230, 220, 255));
        centerText(g, "Every crush launches your suspension. Watch the stage and the walls. 3 laps.", 474, new Color(255, 210, 60));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("Impact", Font.BOLD, 130));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        centerText(g, txt, H / 2 + 45, new Color(255, 200, 40));
    }

    private void drawHud(Graphics2D g) {
        if (trucks.size() < 2) return;
        Truck a = trucks.get(0), b = trucks.get(1);
        drawPanel(g, a, 14, "P1");
        drawPanel(g, b, W - 254, vsAI ? "CPU" : "P2");
        g.setColor(new Color(10, 5, 20, 190));
        g.fillRoundRect(W / 2 - 150, 8, 300, 52, 14, 14);
        g.setColor(new Color(255, 120, 30));
        g.drawRoundRect(W / 2 - 150, 8, 300, 52, 14, 14);
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        centerText(g, String.format("%02d:%05.2f", (int) (raceTime / 60), raceTime % 60), 34, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 13));
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? "P1" : (vsAI ? "CPU" : "P2");
        centerText(g, "LEADER " + lead + "   CROWD " + (int) (excitement * 100) + "%", 52, new Color(255, 200, 120));
    }

    private void drawPanel(Graphics2D g, Truck t, int x, String tag) {
        g.setColor(new Color(10, 5, 20, 190));
        g.fillRoundRect(x, 8, 240, 78, 14, 14);
        g.setColor(t.body);
        g.fillRoundRect(x, 8, 9, 78, 8, 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        String lapTxt = t.finished ? String.format("DONE %.2fs", t.finishTime) : "LAP " + Math.min(t.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(tag + "  " + lapTxt, x + 18, 28);
        g.setFont(new Font("Monospaced", Font.PLAIN, 12));
        g.drawString("CRUSH x" + t.crushes, x + 166, 28);
        g.setColor(new Color(40, 30, 40));
        g.fillRect(x + 18, 38, 210, 9);
        g.fillRect(x + 18, 53, 210, 9);
        double hp = Util.clamp(t.health / 100, 0, 1);
        g.setColor(Util.mix(new Color(230, 40, 30), new Color(110, 220, 70), hp));
        g.fillRect(x + 18, 38, (int) (210 * hp), 9);
        g.setColor(t.boostFuel > 30 ? new Color(255, 140, 30) : new Color(170, 80, 30));
        g.fillRect(x + 18, 53, (int) (210 * Util.clamp(t.boostFuel / 100, 0, 1)), 9);
        g.setFont(new Font("Monospaced", Font.PLAIN, 10));
        g.setColor(new Color(200, 190, 220));
        g.drawString(t.alive ? "ARMOR / NITRO   SUSP " + (int) Math.abs(t.bounce) : "WRECKED - towing back", x + 18, 78);
    }

    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(10, 5, 20, 150));
        g.fillRect(0, 0, W, H);
        Truck a = trucks.get(0), b = trucks.get(1);
        String winner;
        if (a.finished && (!b.finished || a.finishTime <= b.finishTime)) winner = "PLAYER 1";
        else if (b.finished) winner = vsAI ? "COMPUTER" : "PLAYER 2";
        else winner = "NOBODY";
        g.setFont(new Font("Impact", Font.BOLD, 70));
        centerText(g, "SMASHED IT!", H / 2 - 80, new Color(255, 150, 30));
        g.setFont(new Font("SansSerif", Font.BOLD, 32));
        centerText(g, "WINNER: " + winner, H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        centerText(g, String.format("P1 %s (%d crushes)   |   %s %s (%d crushes)",
                a.finished ? String.format("%.2fs", a.finishTime) : "DNF", a.crushes,
                vsAI ? "CPU" : "P2", b.finished ? String.format("%.2fs", b.finishTime) : "DNF", b.crushes), H / 2 + 25, new Color(230, 220, 255));
        centerText(g, "R = rematch    M = menu    ESC = quit", H / 2 + 70, new Color(255, 210, 60));
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int code = e.getKeyCode();
        keys.add(code);
        synchronized (lock) {
            if (state == State.MENU) {
                if (code == KeyEvent.VK_1) { vsAI = false; setupRace(); }
                else if (code == KeyEvent.VK_2) { vsAI = true; setupRace(); }
            } else if (state == State.FINISHED) {
                if (code == KeyEvent.VK_R) setupRace();
                else if (code == KeyEvent.VK_M) { state = State.MENU; trucks.clear(); }
            }
        }
        if (code == KeyEvent.VK_ESCAPE) System.exit(0);
    }

    @Override
    public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }

    @Override
    public void keyTyped(KeyEvent e) {}
}
