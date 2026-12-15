import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame2 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Snowboard Cross — Extreme Sports Racing");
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
    enum Kind { SNOW, SPARKLE, SMOKE, FLAME, CONFETTI }

    double x, y, vx, vy, life, maxLife, size, growth, rot, spin;
    final Color color;
    final Kind kind;

    Particle(double x, double y, double vx, double vy, double life, double size, double growth, Color color, Kind kind) {
        this.x = x; this.y = y; this.vx = vx; this.vy = vy;
        this.life = life; this.maxLife = life;
        this.size = size; this.growth = growth;
        this.color = color; this.kind = kind;
        this.rot = Math.random() * Math.PI * 2;
        this.spin = (Math.random() - 0.5) * 10;
    }

    boolean update(double dt) {
        x += vx * dt;
        y += vy * dt;
        double d = Math.pow(kind == Kind.SNOW ? 0.94 : 0.975, dt * 60);
        vx *= d; vy *= d;
        if (kind == Kind.CONFETTI) vy += 45 * dt;
        if (kind == Kind.SMOKE) vy -= 6 * dt;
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
            if (p.kind == Particle.Kind.SPARKLE) {
                g.draw(new Line2D.Double(p.x - s, p.y, p.x + s, p.y));
                g.draw(new Line2D.Double(p.x, p.y - s, p.x, p.y + s));
            } else if (p.kind == Particle.Kind.CONFETTI) {
                AffineTransform old = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(p.rot);
                g.fill(new Rectangle2D.Double(-s / 2, -s / 3, s, s * 0.66));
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
                    size * (0.6 + Math.random() * 0.8), size, c, kind));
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
        Point2D.Double a = centerline.get(((i - 1) % n + n) % n), b = centerline.get((i + 1) % n);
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

    Path2D.Double offsetPath(double offset, int from, int count, boolean close) {
        Path2D.Double path = new Path2D.Double();
        for (int k = 0; k <= count && k <= size(); k++) {
            Point2D.Double p = pointAtOffset(from + k, offset);
            if (k == 0) path.moveTo(p.x, p.y); else path.lineTo(p.x, p.y);
        }
        if (close) path.closePath();
        return path;
    }

    Path2D.Double offsetPath(double offset) { return offsetPath(offset, 0, size() - 1, true); }
}

class PowderDrift {
    final double x, y, r;
    private final double[] lumpA = new double[7], lumpR = new double[7];

    PowderDrift(double x, double y, double r, Random rnd) {
        this.x = x; this.y = y; this.r = r;
        for (int i = 0; i < 7; i++) { lumpA[i] = rnd.nextDouble() * Math.PI * 2; lumpR[i] = 0.35 + rnd.nextDouble() * 0.45; }
    }

    boolean contains(double px, double py) { return Math.hypot(px - x, py - y) < r; }

    void draw(Graphics2D g, double t) {
        g.setColor(new Color(150, 170, 200, 70));
        g.fill(new Ellipse2D.Double(x - r + 5, y - r * 0.8 + 8, r * 2, r * 1.7));
        for (int i = 0; i < 7; i++) {
            double lx = x + Math.cos(lumpA[i]) * r * 0.45, ly = y + Math.sin(lumpA[i]) * r * 0.4;
            double lr = r * lumpR[i];
            g.setPaint(new RadialGradientPaint(new Point2D.Double(lx - lr * 0.3, ly - lr * 0.4), (float) lr,
                    new float[]{0f, 1f}, new Color[]{new Color(255, 255, 255), new Color(214, 228, 245)}));
            g.fill(new Ellipse2D.Double(lx - lr, ly - lr * 0.85, lr * 2, lr * 1.7));
        }
        for (int i = 0; i < 4; i++) {
            double a = t * 0.7 + i * 1.7;
            double sx = x + Math.cos(a * 1.3 + i) * r * 0.6, sy = y + Math.sin(a + i * 2) * r * 0.5;
            int al = (int) (120 + 120 * Math.sin(t * 5 + i * 2));
            g.setColor(new Color(255, 255, 255, Util.clamp(al, 0, 255) > 0 ? (int) Util.clamp(al, 0, 255) : 0));
            g.draw(new Line2D.Double(sx - 3, sy, sx + 3, sy));
            g.draw(new Line2D.Double(sx, sy - 3, sx, sy + 3));
        }
    }
}

class IceStrip {
    final int from, count;

    IceStrip(int from, int count) { this.from = from; this.count = count; }

    boolean covers(int idx, int n) {
        int d = ((idx - from) % n + n) % n;
        return d <= count;
    }

    void draw(Graphics2D g, Track track, double t) {
        Path2D.Double mid = track.offsetPath(0, from, count, false);
        g.setStroke(new BasicStroke((float) track.trackWidth - 6, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(150, 210, 245, 200));
        g.draw(mid);
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(255, 255, 255, 150));
        for (double o : new double[]{-30, -12, 8, 26}) g.draw(track.offsetPath(o, from + 2, count - 4, false));

        int k = (int) ((t * 40) % (count + 30));
        if (k < count) {
            Point2D.Double a = track.pointAtOffset(from + k, -track.halfWidth + 4), b = track.pointAtOffset(from + k + 3, track.halfWidth - 4);
            g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(255, 255, 255, 120));
            g.draw(new Line2D.Double(a, b));
        }
        g.setStroke(new BasicStroke(1));
    }
}

class PineTree {
    final double x, y, size, phase;

    PineTree(double x, double y, double size, double phase) { this.x = x; this.y = y; this.size = size; this.phase = phase; }

    double radius() { return size * 0.45; }

    void draw(Graphics2D g, double t) {
        double sway = Math.sin(t * 1.3 + phase) * size * 0.04;
        g.setColor(new Color(60, 80, 110, 60));
        g.fill(new Ellipse2D.Double(x - size * 0.3, y - size * 0.25, size * 1.3, size * 0.75));
        Color[] tiers = {new Color(22, 74, 52), new Color(30, 96, 64), new Color(42, 118, 78)};
        for (int k = 0; k < 3; k++) {
            double s = size * (1 - k * 0.27);
            double ox = sway * k;
            g.setColor(tiers[k]);
            Path2D.Double star = new Path2D.Double();
            for (int i = 0; i < 16; i++) {
                double a = i * Math.PI / 8, rr = (i % 2 == 0 ? s : s * 0.62) / 2;
                double px = x + ox + Math.cos(a) * rr, py = y + Math.sin(a) * rr;
                if (i == 0) star.moveTo(px, py); else star.lineTo(px, py);
            }
            star.closePath();
            g.fill(star);
            g.setColor(new Color(245, 250, 255, 200));
            g.fill(new Ellipse2D.Double(x + ox - s * 0.2, y - s * 0.28, s * 0.3, s * 0.18));
        }
    }
}

class Boarder {
    double rescueTimer;
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped;
    double respawnTimer, lastArcLen, unwrappedDistance, finishTime = -1, spinTimer, ghostTimer, bumpCooldown;
    int lap, idx;
    boolean onIce, inPowder;
    String msg = "";
    double msgTimer;
    Color msgColor = Color.WHITE;
    final double[] trailX = new double[48], trailY = new double[48], trailA = new double[48];
    int trailHead, trailCount;
    private double trailTimer, sprayTimer;

    final Color jacket, board, pants;
    final String label;
    private final ParticleSystem particles;

    static final double MAX_SPEED = 390, MAX_REVERSE = -90, ACCEL = 270, BRAKE = 480, FRICTION = 110;
    static final double TURN_RATE = 3.0, GRIP = 6.5, BOOST_MULT = 1.45, RADIUS = 14;

    Boarder(double x, double y, double angle, Color jacket, Color board, Color pants, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.jacket = jacket; this.board = board; this.pants = pants;
        this.label = label; this.particles = ps;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track, List<PowderDrift> drifts, List<IceStrip> ice, double time) {
        justLapped = false;
        if (msgTimer > 0) msgTimer -= dt;
        if (ghostTimer > 0) ghostTimer -= dt;
        if (bumpCooldown > 0) bumpCooldown -= dt;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        idx = track.nearestIndex(x, y);
        boolean onTrack = Math.abs(track.lateralOffset(idx, x, y)) < track.halfWidth;
        boolean wasIce = onIce, wasPowder = inPowder;
        onIce = false;
        for (IceStrip s : ice) onIce |= s.covers(idx, track.size()) && onTrack;
        inPowder = false;
        for (PowderDrift d : drifts) inPowder |= d.contains(x, y);
        if (onIce && !wasIce) say("GLARE ICE!", new Color(140, 220, 255));
        if (inPowder && !wasPowder) say("DEEP POWDER!", new Color(255, 255, 255));

        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 6.5 * dt;
            speed *= Math.pow(0.95, dt * 60);
        } else {
            boosting = in.boost && boostFuel > 5 && in.throttle > 0;
            double top = MAX_SPEED * (boosting ? BOOST_MULT : 1) * (onTrack ? 1 : 0.55)
                    * (inPowder ? 0.4 : 1) * (onIce ? 1.2 : 1);
            double acc = ACCEL * (boosting ? BOOST_MULT : 1) * (onIce ? 1.25 : 1) * (inPowder ? 0.45 : 1);
            if (in.throttle > 0.05) speed += acc * dt;
            else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt * (onIce ? 0.35 : 1);
            else if (speed > 0) speed = Math.max(0, speed - FRICTION * (onIce ? 0.3 : 1) * dt);
            else speed = Math.min(0, speed + FRICTION * dt);
            if (speed > top) speed = Math.max(top, speed - (inPowder ? 900 : BRAKE * 0.7) * dt);
            speed = Math.max(MAX_REVERSE, speed);
            double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1.0);
            angle += in.steer * TURN_RATE * (inPowder ? 0.7 : 1) * dt * sf * (speed < 0 ? -1 : 1);
        }
        double grip = onIce ? 1.3 : inPowder ? 4.5 : Math.max(2.5, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 2.5);
        if (!onTrack && !inPowder) grip *= 0.85;
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (Math.cos(angle) * speed - vx) * blend;
        vy += (Math.sin(angle) * speed - vy) * blend;
        x += vx * dt;
        y += vy * dt;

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
        double spd = Math.hypot(vx, vy);
        trailTimer -= dt;
        if (trailTimer <= 0 && spd > 20) {
            trailTimer = 0.035;
            trailX[trailHead] = x; trailY[trailHead] = y; trailA[trailHead] = angle;
            trailHead = (trailHead + 1) % trailX.length;
            trailCount = Math.min(trailCount + 1, trailX.length);
        }
        sprayTimer -= dt;
        if (sprayTimer > 0 || spd < 40) return;
        sprayTimer = inPowder ? 0.015 : 0.05;
        double slip = Math.abs(Util.normalizeAngle(Math.atan2(vy, vx) - angle));
        int count = inPowder ? 3 : (slip > 0.25 ? 2 : 1);
        for (int i = 0; i < count; i++) {
            double side = Math.random() < 0.5 ? -1 : 1;
            double px = x - Math.cos(angle) * 10, py = y - Math.sin(angle) * 10;
            double sx = -Math.sin(angle) * side * (60 + slip * 120), sy = Math.cos(angle) * side * (60 + slip * 120);
            particles.add(new Particle(px, py, sx - vx * 0.2 + (Math.random() - 0.5) * 40, sy - vy * 0.2 + (Math.random() - 0.5) * 40,
                    0.5 + Math.random() * 0.5, inPowder ? 8 + Math.random() * 6 : 4 + Math.random() * 4, 10,
                    new Color(250, 252, 255, inPowder ? 230 : 170), Particle.Kind.SNOW));
        }
        if (onIce && Math.random() < 0.5) {
            particles.add(new Particle(x + (Math.random() - 0.5) * 20, y + (Math.random() - 0.5) * 20, 0, 0, 0.4, 3, 0,
                    new Color(200, 240, 255, 230), Particle.Kind.SPARKLE));
        }
        if (boosting) {
            particles.add(new Particle(x - Math.cos(angle) * 16, y - Math.sin(angle) * 16, -vx * 0.25, -vy * 0.25,
                    0.3, 7, 8, new Color(120, 200, 255, 200), Particle.Kind.FLAME));
        }
    }

    private void say(String m, Color c) { msg = m; msgColor = c; msgTimer = 1.2; }

    void damage(double amount) {
        if (!alive) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.0;
            particles.burst(x, y, 36, 180, new Color(255, 255, 255, 230), Particle.Kind.SNOW, 9, 1.0);
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = 0; vx = 0; vy = 0; spinTimer = 0;
        ghostTimer = 1.8;
        int i = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(i);
        x = p.x; y = p.y;
        angle = track.tangentAngle(i);
        trailCount = 0;
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    void drawTrail(Graphics2D g) {
        if (trailCount < 2) return;
        g.setStroke(new BasicStroke(1.6f));
        for (int k = 1; k < trailCount; k++) {
            int i0 = ((trailHead - k) % trailX.length + trailX.length) % trailX.length;
            int i1 = ((trailHead - k - 1) % trailX.length + trailX.length) % trailX.length;
            if (Math.hypot(trailX[i0] - trailX[i1], trailY[i0] - trailY[i1]) > 40) continue;
            int a = (int) (110 * (1 - k / (double) trailCount));
            g.setColor(new Color(120, 150, 190, a));
            for (double side : new double[]{-3.5, 3.5}) {
                double nx0 = -Math.sin(trailA[i0]) * side, ny0 = Math.cos(trailA[i0]) * side;
                double nx1 = -Math.sin(trailA[i1]) * side, ny1 = Math.cos(trailA[i1]) * side;
                g.draw(new Line2D.Double(trailX[i0] + nx0, trailY[i0] + ny0, trailX[i1] + nx1, trailY[i1] + ny1));
            }
        }
        g.setStroke(new BasicStroke(1));
    }

    void draw(Graphics2D g, double time) {
        if (!alive || (ghostTimer > 0 && ((int) (time * 12)) % 2 == 0)) return;
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(angle);
        g.setColor(new Color(60, 80, 120, 70));
        g.fill(new RoundRectangle2D.Double(-17, -3, 38, 12, 10, 10));
        if (boosting) {
            g.setColor(new Color(140, 210, 255, 170));
            g.fill(new Ellipse2D.Double(-32, -5, 16, 10));
        }

        g.setColor(board);
        g.fill(new RoundRectangle2D.Double(-19, -5, 38, 10, 9, 9));
        g.setColor(board.darker());
        g.draw(new RoundRectangle2D.Double(-19, -5, 38, 10, 9, 9));
        g.setColor(new Color(255, 255, 255, 200));
        g.fill(new Rectangle2D.Double(-12, -1, 24, 2));

        g.setColor(new Color(30, 30, 36));
        g.fill(new RoundRectangle2D.Double(-9, -4, 5, 8, 2, 2));
        g.fill(new RoundRectangle2D.Double(5, -4, 5, 8, 2, 2));

        g.setColor(pants);
        g.fill(new Ellipse2D.Double(-9, -4, 6, 8));
        g.fill(new Ellipse2D.Double(4, -4, 6, 8));
        double lean = Math.sin(time * 3 + x * 0.01) * 1.2;
        g.setColor(jacket);
        g.fill(new Ellipse2D.Double(-9, -5 + lean, 18, 10));
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-7, lean, -15, 4 + lean));
        g.draw(new Line2D.Double(7, lean, 15, -3 + lean));
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(240, 240, 245));
        g.fill(new Ellipse2D.Double(-15.5, 2.5 + lean, 3.5, 3.5));
        g.fill(new Ellipse2D.Double(13.5, -4.5 + lean, 3.5, 3.5));

        g.setColor(jacket.darker());
        g.fill(new Ellipse2D.Double(-5, -5 + lean, 10, 10));
        g.setColor(new Color(255, 190, 40));
        g.fill(new Arc2D.Double(-5, -5 + lean, 10, 10, -60, 120, Arc2D.CHORD));
        g.setTransform(old);

        double hp = Util.clamp(health / 100.0, 0, 1);
        int by = (int) y - 28;
        g.setColor(new Color(0, 0, 0, 110));
        g.fillRect((int) x - 17, by, 34, 5);
        g.setColor(hp > 0.5 ? new Color(90, 210, 120) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 16, by + 1, (int) (32 * hp), 3);
        if (msgTimer > 0) {
            g.setFont(new Font("SansSerif", Font.BOLD, 13));
            int w = g.getFontMetrics().stringWidth(msg);
            int my = (int) (by - 6 - (1.2 - msgTimer) * 16);
            double a = Util.clamp(msgTimer, 0, 1);
            g.setColor(new Color(20, 40, 80, (int) (180 * a)));
            g.drawString(msg, (int) x - w / 2 + 1, my + 1);
            g.setColor(Util.alpha(msgColor, 255 * a));
            g.drawString(msg, (int) x - w / 2, my);
        }
    }
}

class AIDriver {
    private final Boarder me;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer, lane;
    private double reverseSteer = 1;
    private final int[] driftIdx;
    private final double[] driftOff;

    AIDriver(Boarder me, Track track, List<PowderDrift> drifts) {
        this.me = me;
        this.track = track;
        driftIdx = new int[drifts.size()];
        driftOff = new double[drifts.size()];
        for (int k = 0; k < drifts.size(); k++) {
            PowderDrift d = drifts.get(k);
            driftIdx[k] = track.nearestIndex(d.x, d.y);
            driftOff[k] = track.lateralOffset(driftIdx[k], d.x, d.y);
        }
    }

    InputState think(double dt, Boarder rival) {
        InputState in = new InputState();
        in.throttle = 1;
        if (reverseTimer > 0) { reverseTimer -= dt; in.throttle = -1; in.steer = reverseSteer; return in; }
        stuckTimer = Math.abs(me.speed) < 20 && me.alive ? stuckTimer + dt : 0;
        if (stuckTimer > 1.2) { stuckTimer = 0; reverseTimer = 1.1; reverseSteer = -reverseSteer; }
        int n = track.size(), i = track.nearestIndex(me.x, me.y);

        double wantLane = 0;
        int bestGap = Integer.MAX_VALUE;
        for (int k = 0; k < driftIdx.length; k++) {
            int gap = ((driftIdx[k] - i) % n + n) % n;
            if (gap < 75 && gap < bestGap) { bestGap = gap; wantLane = -Math.signum(driftOff[k]) * track.halfWidth * 0.45; }
        }
        lane += (wantLane - lane) * Math.min(1, dt * 3);
        Point2D.Double target = track.pointAtOffset(i + 18, lane);
        double diff = Util.normalizeAngle(Math.atan2(target.y - me.y, target.x - me.x) - me.angle);
        if (rival.alive) diff += avoid(rival.x, rival.y, 50, 0.5, 0.3);
        double ahead = Math.abs(Util.normalizeAngle(track.tangentAngle((i + 60) % n) - track.tangentAngle(i)));
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double want = Util.clamp(410 - ahead * 160, 230, 430) * (me.onIce ? 0.85 : 1);
        in.throttle = me.speed > want + 25 ? -1 : me.speed > want ? 0 : 1;
        if (Math.abs(diff) > 1.2) in.throttle = 0.2;
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && ahead < 0.3 && boostCooldown <= 0 && Math.random() < 0.02) boostCooldown = 2.4;
        in.boost = boostCooldown > 1.5 && !me.onIce;
        return in;
    }

    private double avoid(double ox, double oy, double range, double cone, double push) {
        double dx = ox - me.x, dy = oy - me.y;
        if (Math.hypot(dx, dy) > range) return 0;
        double a = Util.normalizeAngle(Math.atan2(dy, dx) - me.angle);
        if (Math.abs(a) > cone) return 0;
        return a < 0 ? push : -push;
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
    private final List<PowderDrift> drifts = new ArrayList<>();
    private final List<IceStrip> ice = new ArrayList<>();
    private final List<PineTree> trees = new ArrayList<>();
    private volatile List<Boarder> riders = new ArrayList<>();
    private volatile ParticleSystem particles = new ParticleSystem();
    private final ParticleSystem ambient = new ParticleSystem();
    private volatile AIDriver ai;
    private volatile double countdownTimer, raceTime, time, finishGrace;
    private final BufferedImage staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private final double[] flakeX = new double[260], flakeY = new double[260], flakeZ = new double[260];
    private static final double LIFT_X1 = 330, LIFT_Y1 = 250, LIFT_X2 = 950, LIFT_Y2 = 545;

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        track = new Track(superellipse(640, 404, 470, 246, 4.2), 720, 96);
        int n = track.size();

        double[][] iceAt = {{420, 650}, {860, 650}, {170, 404}, {420, 158}, {860, 158}, {1110, 404}};
        for (double[] c : iceAt) ice.add(new IceStrip(track.nearestIndex(c[0], c[1]) - 15, 30));
        Random r = new Random(21);

        double[] fr = {0.13, 0.20, 0.27, 0.40, 0.47, 0.63, 0.70, 0.77, 0.90, 0.96};
        for (int k = 0; k < fr.length; k++) {
            double side = k % 2 == 0 ? 1 : -1;
            Point2D.Double p = track.pointAtOffset((int) (n * fr[k]), side * track.halfWidth * 0.55);
            drifts.add(new PowderDrift(p.x, p.y, 22 + r.nextInt(9), r));
        }

        for (int i = 0; i < n; i += 9) {
            for (int layer = 0; layer < 2; layer++) {
                if (r.nextDouble() < 0.55) {
                    double off = -track.innerSign * (track.halfWidth + 52 + layer * 45 + r.nextInt(20));
                    Point2D.Double p = track.pointAtOffset(i, off);
                    if (p.y > 110 && p.y < H - 8 && p.x > 8 && p.x < W - 8) trees.add(new PineTree(p.x, p.y, 26 + r.nextInt(14), r.nextDouble() * 6));
                }
            }
            if (r.nextDouble() < 0.35) {
                Point2D.Double p = track.pointAtOffset(i, track.innerSign * (track.halfWidth + 62 + r.nextInt(40)));
                boolean lodge = p.x > 770 && p.x < 950 && p.y > 230 && p.y < 370;
                if (!lodge && (Math.abs(p.x - 640) > 120 || Math.abs(p.y - 404) > 90)) trees.add(new PineTree(p.x, p.y, 24 + r.nextInt(12), r.nextDouble() * 6));
            }
        }
        for (int i = 0; i < flakeX.length; i++) { flakeX[i] = r.nextDouble() * W; flakeY[i] = r.nextDouble() * H; flakeZ[i] = 0.4 + r.nextDouble() * 1.2; }
        renderStaticLayer();
    }

    private static List<Point2D.Double> superellipse(double cx, double cy, double a, double b, double e) {
        List<Point2D.Double> pts = new ArrayList<>();
        for (int i = 0; i < 1200; i++) {
            double t = Math.PI / 2 + 2 * Math.PI * i / 1200.0;
            double c = Math.cos(t), s = Math.sin(t);
            pts.add(new Point2D.Double(cx + Math.signum(c) * Math.pow(Math.abs(c), 2 / e) * a,
                    cy + Math.signum(s) * Math.pow(Math.abs(s), 2 / e) * b));
        }
        return pts;
    }

    private void renderStaticLayer() {
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 90, new Color(236, 242, 250), 0, H, new Color(210, 224, 240)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(4);
        for (int i = 0; i < 260; i++) {
            g.setColor(new Color(180, 200, 228, 60));
            double x = r.nextInt(W), y = 90 + r.nextInt(H - 90), w = 30 + r.nextInt(90);
            g.fill(new Ellipse2D.Double(x, y, w, w * 0.25));
        }

        g.setStroke(new BasicStroke((float) track.trackWidth + 16, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(170, 190, 220));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(246, 249, 253));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke(1.2f));
        g.setColor(new Color(200, 214, 234));
        for (int i = 0; i < track.size(); i += 3) {
            Point2D.Double a = track.pointAtOffset(i, -track.halfWidth + 4), b = track.pointAtOffset(i, track.halfWidth - 4);
            g.draw(new Line2D.Double(a.x + (b.x - a.x) * 0.1, a.y + (b.y - a.y) * 0.1, a.x + (b.x - a.x) * 0.9, a.y + (b.y - a.y) * 0.9));
        }
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[]{10, 16}, 0));
        g.setColor(new Color(40, 90, 200, 170));
        g.draw(track.offsetPath(track.halfWidth));
        g.setColor(new Color(220, 40, 60, 170));
        g.draw(track.offsetPath(-track.halfWidth));
        g.setStroke(new BasicStroke(1));
        for (int i = 0; i < track.size(); i += 36) {
            for (double side : new double[]{1, -1}) {
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 8));
                g.setColor(new Color(60, 60, 70));
                g.fill(new Rectangle2D.Double(p.x - 1, p.y - 14, 2, 14));
                g.setColor(side > 0 ? new Color(30, 90, 220) : new Color(220, 40, 60));
                g.fill(new Rectangle2D.Double(p.x + 1, p.y - 14, 10, 7));
            }
        }

        Point2D.Double s1 = track.pointAtOffset(0, -track.halfWidth), s2 = track.pointAtOffset(0, track.halfWidth);
        for (int k = 0; k < 10; k++) {
            for (int row = 0; row < 2; row++) {
                double t = (k + 0.5) / 10, px = s1.x + (s2.x - s1.x) * t, py = s1.y + (s2.y - s1.y) * t;
                g.setColor((k + row) % 2 == 0 ? new Color(20, 30, 50) : Color.WHITE);
                g.fill(new Rectangle2D.Double(px - 4.8 + (row - 1) * 9.6 + 4.8, py - 4.8, 9.6, 9.6));
            }
        }

        g.setColor(new Color(90, 110, 140, 70));
        g.fill(new Rectangle2D.Double(812, 276, 120, 78));
        g.setColor(new Color(120, 76, 50));
        g.fill(new Rectangle2D.Double(800, 266, 112, 72));
        g.setColor(new Color(180, 40, 40));
        Path2D.Double roof = new Path2D.Double();
        roof.moveTo(792, 260); roof.lineTo(920, 260); roof.lineTo(856, 302); roof.closePath();
        g.fill(roof);
        g.setColor(new Color(250, 252, 255));
        g.fill(new Rectangle2D.Double(792, 258, 128, 6));
        g.setColor(new Color(255, 220, 130));
        g.fill(new Rectangle2D.Double(812, 312, 14, 12));
        g.fill(new Rectangle2D.Double(884, 312, 14, 12));
        g.setColor(new Color(80, 80, 90));
        g.fill(new Rectangle2D.Double(880, 264, 10, 14));
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 44));
        g.setColor(new Color(150, 175, 210, 120));
        g.drawString("SBX", 560, 470);
        g.dispose();
    }

    private void setupRace() {
        synchronized (lock) {
            ParticleSystem ps = new ParticleSystem();
            double ang = track.tangentAngle(4);
            Point2D.Double a = track.pointAtOffset(4, -22), b = track.pointAtOffset(4, 22);
            Boarder p1 = new Boarder(a.x, a.y, ang, new Color(240, 70, 60), new Color(30, 30, 40), new Color(40, 40, 50), "1", ps);
            Boarder p2 = new Boarder(b.x, b.y, ang, new Color(60, 200, 120), new Color(250, 210, 40), new Color(30, 60, 110), vsAI ? "CPU" : "2", ps);
            List<Boarder> list = new ArrayList<>();
            for (Boarder k : new Boarder[]{p1, p2}) {
                k.idx = track.nearestIndex(k.x, k.y);
                k.lastArcLen = track.cumulativeLength[k.idx];
                list.add(k);
            }
            particles = ps;
            riders = list;
            ai = vsAI ? new AIDriver(p2, track, drifts) : null;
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
        for (int i = 0; i < flakeX.length; i++) {
            flakeY[i] += (30 + 40 * flakeZ[i]) * dt;
            flakeX[i] += (Math.sin(time * 0.8 + i) * 18 + 12) * flakeZ[i] * dt;
            if (flakeY[i] > H + 5) { flakeY[i] = -5; flakeX[i] = Math.random() * W; }
            if (flakeX[i] > W + 5) flakeX[i] = -5;
        }
        if (Math.random() < 0.25) {
            ambient.add(new Particle(885, 262, 8 + Math.random() * 6, -18 - Math.random() * 10, 2.5, 6, 9,
                    new Color(200, 205, 215, 120), Particle.Kind.SMOKE));
        }
        ambient.update(dt);
        if (state == State.COUNTDOWN) {
            countdownTimer -= dt;
            if (countdownTimer <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        } else if (state == State.FINISHED && Math.random() < 0.25) {
            Color[] cc = {new Color(255, 80, 80), new Color(255, 220, 40), new Color(60, 160, 255), new Color(80, 220, 140)};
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
        Boarder p1 = riders.get(0), p2 = riders.get(1);
        InputState in1 = readKeys(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = ai != null ? ai.think(dt, p1)
                : readKeys(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        p1.update(dt, in1, track, drifts, ice, time);
        p2.update(dt, in2, track, drifts, ice, time);
        collideRiders(p1, p2);
        for (Boarder b : riders) {
            for (PineTree t : trees) collideTree(b, t);
            if (b.x < 12 || b.x > W - 12) { b.vx = -b.vx * 0.4; b.speed *= 0.5; }
            if (b.y < 100 || b.y > H - 12) { b.vy = -b.vy * 0.4; b.speed *= 0.5; }
            b.x = Util.clamp(b.x, 12, W - 12);
            b.y = Util.clamp(b.y, 100, H - 12);
            if (b.justLapped && !b.finished) {
                Point2D.Double s = track.centerline.get(0);
                particles.burst(s.x, s.y, 30, 160, new Color(255, 220, 60), Particle.Kind.CONFETTI, 5, 1.2);
            }
            if (!b.finished && b.lap >= TOTAL_LAPS) { b.finished = true; b.finishTime = raceTime; }
        }
        if (p1.finished || p2.finished) finishGrace += dt;
        if ((p1.finished && p2.finished) || finishGrace > 20) state = State.FINISHED;
    }

    private void collideRiders(Boarder a, Boarder b) {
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
            if (rel > 140) { a.spinOut(0.35); b.spinOut(0.35); }
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 12, 140, new Color(255, 255, 255, 220), Particle.Kind.SNOW, 6, 0.5);
        }
    }

    private void collideTree(Boarder b, PineTree t) {
        if (!b.alive) return;
        double dx = b.x - t.x, dy = b.y - t.y, d = Math.hypot(dx, dy), min = b.radius() + t.radius();
        if (d < min && d > 1e-4) {
            b.x += dx / d * (min - d); b.y += dy / d * (min - d);
            double impact = Math.abs(b.speed);
            if (b.bumpCooldown <= 0 && impact > 50) {
                b.damage(impact * 0.045);
                b.bumpCooldown = 0.4;
                particles.burst(t.x, t.y, 14, 90, new Color(250, 252, 255, 230), Particle.Kind.SNOW, 7, 0.9);
            }
            b.speed *= -0.3;
            if (impact > 160) b.spinOut(0.45);
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double t = time;
        g.drawImage(staticLayer, 0, 0, null);
        for (IceStrip s : ice) s.draw(g, track, t);
        for (PowderDrift d : drifts) d.draw(g, t);
        List<Boarder> rs = riders;
        for (Boarder b : rs) b.drawTrail(g);
        particles.draw(g);
        for (Boarder b : rs) b.draw(g, t);
        for (PineTree tr : trees) tr.draw(g, t);
        ambient.draw(g);
        drawLift(g, t);
        drawSky(g, t);
        drawSnowfall(g);
        switch (state) {
            case MENU: drawMenu(g, t); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }

    private void drawLift(Graphics2D g, double t) {
        double len = Math.hypot(LIFT_X2 - LIFT_X1, LIFT_Y2 - LIFT_Y1);
        double ux = (LIFT_X2 - LIFT_X1) / len, uy = (LIFT_Y2 - LIFT_Y1) / len;
        for (int k = 0; k <= 3; k++) {
            double px = LIFT_X1 + ux * len * k / 3, py = LIFT_Y1 + uy * len * k / 3;
            g.setColor(new Color(90, 100, 120, 80));
            g.fill(new Ellipse2D.Double(px - 6 + 10, py - 3 + 14, 14, 7));
            g.setColor(new Color(110, 116, 130));
            g.fill(new Rectangle2D.Double(px - 10, py - 3, 20, 6));
        }
        g.setColor(new Color(50, 50, 60));
        for (double side : new double[]{-6, 6}) {
            g.draw(new Line2D.Double(LIFT_X1 - uy * side, LIFT_Y1 + ux * side, LIFT_X2 - uy * side, LIFT_Y2 + ux * side));
        }
        Color[] cc = {new Color(230, 60, 60), new Color(60, 120, 230), new Color(250, 200, 40), new Color(60, 190, 120)};
        for (int k = 0; k < 7; k++) {
            double f = ((t * 22 + k * len / 7) % len);
            double side = 6;
            double px = LIFT_X1 + ux * f - uy * side, py = LIFT_Y1 + uy * f + ux * side;
            double f2 = len - f;
            double qx = LIFT_X1 + ux * f2 + uy * side, qy = LIFT_Y1 + uy * f2 - ux * side;
            for (double[] c : new double[][]{{px, py}, {qx, qy}}) {
                g.setColor(new Color(40, 40, 50));
                g.fill(new Rectangle2D.Double(c[0] - 6, c[1] - 4, 12, 8));
                g.setColor(cc[k % cc.length]);
                g.fill(new Ellipse2D.Double(c[0] - 5, c[1] - 3, 5, 5));
                g.setColor(cc[(k + 1) % cc.length]);
                g.fill(new Ellipse2D.Double(c[0] + 1, c[1] - 3, 5, 5));
            }
        }
    }

    private void drawSky(Graphics2D g, double t) {
        g.setPaint(new GradientPaint(0, 0, new Color(70, 120, 200), 0, 96, new Color(190, 215, 245)));
        g.fillRect(0, 0, W, 96);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(200, 20), 120, new float[]{0f, 1f},
                new Color[]{new Color(255, 255, 230, 200), new Color(255, 255, 230, 0)}));
        g.fill(new Ellipse2D.Double(80, -100, 240, 240));

        double pan1 = Math.sin(t * 0.05) * 25, pan2 = Math.sin(t * 0.05) * 55;
        drawRange(g, pan1, 96, 70, 150, new Color(150, 170, 205), new Color(250, 252, 255), 31);
        drawRange(g, pan2, 96, 40, 90, new Color(90, 115, 150), new Color(230, 238, 250), 77);
        for (int k = 0; k < 40; k++) {
            double x = (k * 37 + pan2 * 1.3) % (W + 80) - 40, y = 92 - (k % 3) * 3;
            g.setColor(new Color(30, 60, 50));
            Path2D.Double tri = new Path2D.Double();
            tri.moveTo(x, y - 18); tri.lineTo(x + 7, y); tri.lineTo(x - 7, y); tri.closePath();
            g.fill(tri);
        }
        g.setPaint(new GradientPaint(0, 88, new Color(236, 242, 250, 0), 0, 104, new Color(236, 242, 250, 255)));
        g.fillRect(0, 88, W, 16);
    }

    private void drawRange(Graphics2D g, double pan, double base, double minH, double maxH, Color rock, Color snow, long seed) {
        Random r = new Random(seed);
        Path2D.Double m = new Path2D.Double();
        List<double[]> peaks = new ArrayList<>();
        m.moveTo(-100 + pan, base);
        for (double x = -100; x < W + 140; x += 70 + r.nextInt(70)) {
            double h = minH + r.nextDouble() * (maxH - minH);
            double px = x + pan, py = base - h * 0.55;
            m.lineTo(px, py);
            peaks.add(new double[]{px, py, h});
            m.lineTo(px + 35 + r.nextInt(25), base - h * 0.2);
        }
        m.lineTo(W + 200, base);
        m.closePath();
        g.setColor(rock);
        g.fill(m);
        g.setColor(snow);
        for (double[] p : peaks) {
            Path2D.Double cap = new Path2D.Double();
            cap.moveTo(p[0], p[1]);
            cap.lineTo(p[0] + p[2] * 0.12, p[1] + p[2] * 0.12);
            cap.lineTo(p[0] + 2, p[1] + p[2] * 0.08);
            cap.lineTo(p[0] - p[2] * 0.12, p[1] + p[2] * 0.13);
            cap.closePath();
            g.fill(cap);
        }
    }

    private void drawSnowfall(Graphics2D g) {
        for (int i = 0; i < flakeX.length; i++) {
            double s = 1.5 + flakeZ[i] * 2.2;
            g.setColor(new Color(255, 255, 255, (int) (120 + flakeZ[i] * 80)));
            g.fill(new Ellipse2D.Double(flakeX[i], flakeY[i], s, s));
        }
    }

    private void centerText(Graphics2D g, String s, int y) {
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(10, 30, 70, 170));
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g, double t) {
        g.setColor(new Color(10, 30, 70, 140));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 70));
        shadowText(g, "SNOWBOARD CROSS", 230 + (int) (Math.sin(t * 2) * 4), new Color(150, 220, 255));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "Extreme Sports Racing #2  —  Alpine Powder", 275, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        shadowText(g, "[1] Two Players        [2] Vs Computer", 360, new Color(255, 230, 120));
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D + SPACE boost      P2: Arrow keys + ENTER boost", 410, Color.WHITE);
        shadowText(g, "Fresh powder drifts swallow your speed — carve around them.", 450, new Color(230, 240, 255));
        shadowText(g, "Blue glare-ice strips are fast but your edges barely bite.", 474, new Color(230, 240, 255));
        shadowText(g, "Trees hurt.  3 laps.  ESC quits.", 498, new Color(230, 240, 255));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 110));
        shadowText(g, countdownTimer > 3 ? "READY" : String.valueOf((int) Math.ceil(countdownTimer)), H / 2 + 30, new Color(255, 120, 80));
    }

    private void drawHud(Graphics2D g) {
        List<Boarder> rs = riders;
        if (rs.size() < 2) return;
        drawRiderHud(g, rs.get(0), 14, "P1");
        drawRiderHud(g, rs.get(1), W - 234, vsAI ? "CPU" : "P2");
        Boarder lead = rs.get(0).unwrappedDistance >= rs.get(1).unwrappedDistance ? rs.get(0) : rs.get(1);
        g.setColor(new Color(10, 30, 70, 160));
        g.fillRoundRect(W / 2 - 170, 10, 340, 30, 12, 12);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        g.setColor(Color.WHITE);
        centerText(g, String.format("TIME %6.1fs   LEADER: %s", raceTime, lead == rs.get(0) ? "P1" : vsAI ? "CPU" : "P2"), 31);
    }

    private void drawRiderHud(Graphics2D g, Boarder b, int x, String tag) {
        int y = 10;
        g.setColor(new Color(10, 30, 70, 160));
        g.fillRoundRect(x, y, 220, 72, 12, 12);
        g.setColor(b.jacket);
        g.fillRoundRect(x, y, 8, 72, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(tag + "  LAP " + Math.min(b.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (b.finished ? "  DONE" : ""), x + 16, y + 20);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, y + 36);
        g.drawString("NOS", x + 16, y + 52);
        g.setColor(new Color(40, 50, 70));
        g.fillRect(x + 44, y + 28, 160, 9);
        g.fillRect(x + 44, y + 44, 160, 9);
        double hp = Util.clamp(b.health / 100, 0, 1);
        g.setColor(hp > 0.5 ? new Color(90, 210, 120) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect(x + 44, y + 28, (int) (160 * hp), 9);
        g.setColor(new Color(110, 200, 255));
        g.fillRect(x + 44, y + 44, (int) (160 * Util.clamp(b.boostFuel / 100, 0, 1)), 9);
        g.setFont(new Font("Monospaced", Font.BOLD, 11));
        String surf = b.inPowder ? "SURFACE: DEEP POWDER" : b.onIce ? "SURFACE: GLARE ICE" : "SURFACE: GROOMED";
        g.setColor(b.inPowder ? Color.WHITE : b.onIce ? new Color(140, 220, 255) : new Color(190, 200, 215));
        g.drawString(surf, x + 16, y + 66);
    }

    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(10, 30, 70, 150));
        g.fillRect(0, 0, W, H);
        List<Boarder> rs = riders;
        Boarder p1 = rs.get(0), p2 = rs.get(1);
        Boarder win = (p1.finished && p2.finished) ? (p1.finishTime <= p2.finishTime ? p1 : p2) : (p1.finished ? p1 : p2);
        String name = win == p1 ? "PLAYER 1" : vsAI ? "COMPUTER" : "PLAYER 2";
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 64));
        shadowText(g, "FINISH LINE!", H / 2 - 70, new Color(150, 220, 255));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, "WINNER: " + name + String.format("  (%.1fs)", win.finishTime), H / 2 - 10, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, "Press R to race again or M for menu", H / 2 + 50, new Color(255, 230, 140));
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
