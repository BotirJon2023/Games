import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame10 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Whitewater Kayak - Extreme Sports Racing #10");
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
    static Color alpha(Color c, int a) { return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) clamp(a, 0, 255)); }
    static Color mix(Color a, Color b, double t) {
        t = clamp(t, 0, 1);
        return new Color((int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}

class InputState {
    double throttle;
    double steer;
    boolean boost;
}

class Particle {
    enum Kind { DUST, SPARK, STREAK, CONFETTI, STAR }
    double x, y, vx, vy, life, maxLife, size, growth;
    Color color;
    Kind kind;

    Particle(double x, double y, double vx, double vy, double life, double size, double growth, Color color, Kind kind) {
        this.x = x; this.y = y; this.vx = vx; this.vy = vy;
        this.life = life; this.maxLife = life; this.size = size; this.growth = growth;
        this.color = color; this.kind = kind;
    }

    boolean update(double dt) {
        x += vx * dt;
        y += vy * dt;
        if (kind == Kind.CONFETTI) { vy += 70 * dt; vx *= 0.985; vy *= 0.985; }
        else { vx *= 0.955; vy *= 0.955; }
        size += growth * dt;
        life -= dt;
        return life > 0 && size > 0.2;
    }

    float alpha() { return (float) Util.clamp(life / maxLife, 0, 1); }
}

class ParticleSystem {
    private final List<Particle> particles = new ArrayList<>();

    synchronized void add(Particle p) { if (particles.size() < 1600) particles.add(p); }
    synchronized void update(double dt) { particles.removeIf(p -> !p.update(dt)); }
    synchronized void clear() { particles.clear(); }

    void confetti(double x, double y) {
        Color[] pal = { new Color(255, 196, 60), new Color(240, 90, 120), new Color(80, 200, 230), new Color(130, 220, 110), Color.WHITE };
        for (int i = 0; i < 40; i++) {
            double a = Math.random() * Math.PI * 2, sp = 80 + Math.random() * 170;
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp - 60, 0.8 + Math.random() * 0.6,
                    3 + Math.random() * 3, -1.5, pal[(int) (Math.random() * pal.length)], Particle.Kind.CONFETTI));
        }
    }

    synchronized void draw(Graphics2D g) {
        Composite old = g.getComposite();
        Stroke os = g.getStroke();
        for (Particle p : particles) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha()));
            g.setColor(p.color);
            double s = Math.max(0.5, p.size);
            switch (p.kind) {
                case STREAK:
                    g.setStroke(new BasicStroke((float) Math.max(1, s * 0.4), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Double(p.x, p.y, p.x - p.vx * 0.06, p.y - p.vy * 0.06));
                    break;
                case CONFETTI:
                    g.fill(new Rectangle2D.Double(p.x - s / 2, p.y - s / 4, s, s / 2));
                    break;
                case STAR:
                    g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
                    g.setColor(new Color(255, 255, 255, 200));
                    g.fill(new Ellipse2D.Double(p.x - s / 5, p.y - s / 5, s / 2.5, s / 2.5));
                    break;
                default:
                    g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
            }
        }
        g.setStroke(os);
        g.setComposite(old);
    }
}

class Track {
    final List<Point2D.Double> centerline = new ArrayList<>();
    final List<Point2D.Double> normals = new ArrayList<>();
    double[] cumulativeLength;
    double totalLength;
    final double trackWidth, halfWidth;
    double innerSign = 1.0;

    Track(List<Point2D.Double> raw, double trackWidth, int samples) {
        this.trackWidth = trackWidth;
        this.halfWidth = trackWidth / 2;
        resample(raw, samples);
        int n = centerline.size();
        cumulativeLength = new double[n];
        for (int i = 1; i < n; i++) cumulativeLength[i] = cumulativeLength[i - 1] + centerline.get(i - 1).distance(centerline.get(i));
        totalLength = cumulativeLength[n - 1] + centerline.get(n - 1).distance(centerline.get(0));
        for (int i = 0; i < n; i++) {
            Point2D.Double prev = centerline.get((i - 1 + n) % n), next = centerline.get((i + 1) % n);
            double tx = next.x - prev.x, ty = next.y - prev.y, len = Math.hypot(tx, ty);
            if (len < 1e-6) len = 1;
            normals.add(new Point2D.Double(-ty / len, tx / len));
        }
        Path2D.Double c = pathAtOffset(0);
        Point2D.Double p = centerline.get(0), nr = normals.get(0);
        innerSign = c.contains(p.x + nr.x * 4, p.y + nr.y * 4) ? 1.0 : -1.0;
    }

    private void resample(List<Point2D.Double> raw, int samples) {
        int m = raw.size();
        double[] cum = new double[m + 1];
        for (int i = 0; i < m; i++) cum[i + 1] = cum[i] + raw.get(i).distance(raw.get((i + 1) % m));
        double total = cum[m];
        int seg = 0;
        for (int k = 0; k < samples; k++) {
            double s = total * k / samples;
            while (seg < m - 1 && cum[seg + 1] < s) seg++;
            Point2D.Double a = raw.get(seg), b = raw.get((seg + 1) % m);
            double segLen = cum[seg + 1] - cum[seg];
            double t = segLen < 1e-9 ? 0 : (s - cum[seg]) / segLen;
            centerline.add(new Point2D.Double(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t));
        }
    }

    int size() { return centerline.size(); }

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

    Point2D.Double pointAtOffset(int i, double off) {
        i = ((i % size()) + size()) % size();
        Point2D.Double p = centerline.get(i), n = normals.get(i);
        return new Point2D.Double(p.x + n.x * off, p.y + n.y * off);
    }

    Point2D.Double tangent(int i) {
        Point2D.Double n = normals.get(((i % size()) + size()) % size());
        return new Point2D.Double(n.y, -n.x);
    }

    double angleAt(int i) { Point2D.Double t = tangent(i); return Math.atan2(t.y, t.x); }

    Path2D.Double pathAtOffset(double off) {
        Path2D.Double path = new Path2D.Double();
        for (int i = 0; i < size(); i++) {
            Point2D.Double p = pointAtOffset(i, off);
            if (i == 0) path.moveTo(p.x, p.y); else path.lineTo(p.x, p.y);
        }
        path.closePath();
        return path;
    }

    Area band(double halfW) {
        Area a = new Area(pathAtOffset(halfW));
        a.exclusiveOr(new Area(pathAtOffset(-halfW)));
        return a;
    }
}

class Rock {
    final double x, y, radius;
    final double[] bumps = new double[9];

    Rock(double x, double y, double radius, Random r) {
        this.x = x; this.y = y; this.radius = radius;
        for (int i = 0; i < bumps.length; i++) bumps[i] = 0.8 + r.nextDouble() * 0.3;
    }

    void draw(Graphics2D g, double time) {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < bumps.length; i++) {
            double a = i * Math.PI * 2 / bumps.length, rr = radius * bumps[i];
            if (i == 0) p.moveTo(x + Math.cos(a) * rr, y + Math.sin(a) * rr); else p.lineTo(x + Math.cos(a) * rr, y + Math.sin(a) * rr);
        }
        p.closePath();
        double pulse = 0.5 + 0.5 * Math.sin(time * 5 + x);
        g.setColor(new Color(255, 255, 255, (int) (90 + 60 * pulse)));
        g.fill(new Ellipse2D.Double(x - radius * 1.45, y - radius * 1.45, radius * 2.9, radius * 2.9));
        g.setColor(new Color(112, 84, 70));
        g.fill(p);
        g.setColor(new Color(150, 118, 96));
        g.fill(new Ellipse2D.Double(x - radius * 0.6, y - radius * 0.7, radius, radius * 0.8));
        g.setColor(new Color(70, 52, 44));
        g.draw(p);
    }
}

class Whirlpool {
    final int anchorIdx;
    final double baseOff, radius = 64, core = 17;
    double x, y, spin, phase;

    Whirlpool(int anchorIdx, double baseOff, double phase) { this.anchorIdx = anchorIdx; this.baseOff = baseOff; this.phase = phase; }

    void update(double dt, Track t, double time) {
        spin += dt * 3.2;
        Point2D.Double p = t.pointAtOffset(anchorIdx + (int) (Math.sin(time * 0.25 + phase) * 8), baseOff + Math.sin(time * 0.4 + phase) * 18);
        x = p.x; y = p.y;
    }

    void draw(Graphics2D g) {
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) radius, new float[] { 0f, 0.35f, 1f },
                new Color[] { new Color(8, 40, 50, 230), new Color(20, 80, 90, 150), new Color(40, 130, 140, 0) }));
        g.fill(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2));
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int arm = 0; arm < 4; arm++) {
            Path2D.Double sp = new Path2D.Double();
            for (int k = 0; k <= 26; k++) {
                double f = k / 26.0, r = core * 0.6 + f * (radius - core * 0.6), a = -spin + arm * Math.PI / 2 + f * 4.2;
                double px = x + Math.cos(a) * r, py = y + Math.sin(a) * r;
                if (k == 0) sp.moveTo(px, py); else sp.lineTo(px, py);
            }
            g.setColor(new Color(220, 250, 250, 120));
            g.draw(sp);
        }
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(0, 20, 26, 220));
        g.fill(new Ellipse2D.Double(x - core * 0.6, y - core * 0.6, core * 1.2, core * 1.2));
    }
}

class Kayak {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped;
    double respawnTimer, spinTimer, invuln, finishTime = -1, offRoadTime, poolImmunity;
    int lap;
    double lastArcLen, unwrappedDistance;
    double animT, strokePhase, lastThrottle, currentFelt, splashTimer, wakeTimer;
    final Color hull, deckStripe, pfd, helmet, blade;
    final String label;
    final ParticleSystem particles;

    static final double MAX_SPEED = 320, MAX_REVERSE = -90, ACCEL = 230, BRAKE = 320, DRAG = 75;
    static final double TURN_RATE = 2.7, GRIP = 3.6, BOOST_MULT = 1.4, RADIUS = 15;

    Kayak(double x, double y, double angle, Color hull, Color deckStripe, Color pfd, Color helmet, Color blade, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.hull = hull; this.deckStripe = deckStripe; this.pfd = pfd; this.helmet = helmet; this.blade = blade;
        this.label = label; this.particles = ps;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track, double cvx, double cvy, double currentStrength) {
        justLapped = false;
        animT += dt;
        currentFelt = currentStrength;
        if (invuln > 0) invuln -= dt;
        if (poolImmunity > 0) poolImmunity -= dt;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        double dist = track.distanceFromCenterline(x, y);
        boolean onWater = dist < track.halfWidth;
        if (!onWater && !finished) offRoadTime += dt;
        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 5.5 * dt;
            speed *= Math.pow(0.4, dt);
            boosting = false;
        } else {
            applyControls(dt, finished ? new InputState() : in, onWater);
        }
        if (finished) speed *= Math.pow(0.3, dt);
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = Math.max(1.8, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 1.4);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        double drift = onWater ? 1.0 : 0.2;
        x += (vx + cvx * drift) * dt;
        y += (vy + cvy * drift) * dt;

        int ni = track.nearestIndex(x, y);
        Point2D.Double c = track.centerline.get(ni);
        double dx = x - c.x, dy = y - c.y, d = Math.hypot(dx, dy), wall = track.halfWidth + 26;
        if (d > wall) {
            double nx = dx / d, ny = dy / d;
            x = c.x + nx * wall; y = c.y + ny * wall;
            double vn = vx * nx + vy * ny;
            if (vn > 0) { vx -= 1.6 * vn * nx; vy -= 1.6 * vn * ny; if (vn > 120) damage(vn * 0.05); }
            speed *= 0.9;
        }
        x = Util.clamp(x, 6, 1274);
        y = Util.clamp(y, 6, 714);

        double s = track.cumulativeLength[ni];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        if (Math.abs(delta) > 120) delta = 0;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;

        if (boosting) boostFuel = Math.max(0, boostFuel - 38 * dt);
        else boostFuel = Math.min(100, boostFuel + 12 * dt);
        emitSpray(dt, onWater);
    }

    private void applyControls(double dt, InputState in, boolean onWater) {
        lastThrottle = in.throttle;
        boosting = in.boost && boostFuel > 5 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1.0) * (onWater ? 1.0 : 0.35);
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? 1.5 : 1.0) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt;
        else speed -= Math.signum(speed) * Math.min(Math.abs(speed), DRAG * dt);
        if (speed > top) speed = Math.max(top, speed - 380 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / 150, 0.45, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
        strokePhase += dt * (in.throttle > 0.05 ? (boosting ? 13 : 8.5) : in.throttle < -0.05 ? -6 : 1.2);
    }

    private void emitSpray(double dt, boolean onWater) {
        wakeTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (wakeTimer <= 0 && spd > 30) {
            wakeTimer = 0.06;
            double sx = x - Math.cos(angle) * 24, sy = y - Math.sin(angle) * 24;
            for (int side = -1; side <= 1; side += 2) {
                double px = -Math.sin(angle) * side, py = Math.cos(angle) * side;
                particles.add(new Particle(sx, sy, px * 40 - vx * 0.1, py * 40 - vy * 0.1, 0.9, 3, 7,
                        new Color(235, 250, 250, 130), Particle.Kind.DUST));
            }
        }
        splashTimer -= dt;
        if (Math.abs(lastThrottle) > 0.05 && splashTimer <= 0 && onWater) {
            splashTimer = boosting ? 0.08 : 0.14;
            double side = Math.sin(strokePhase) > 0 ? -1 : 1;
            double bx = x - Math.sin(angle) * 24 * side, by = y + Math.cos(angle) * 24 * side;
            for (int i = 0; i < 3; i++) {
                particles.add(new Particle(bx, by, (Math.random() - 0.5) * 70 - vx * 0.2, (Math.random() - 0.5) * 70 - vy * 0.2,
                        0.4, 2.5, 3, new Color(255, 255, 255, 200), Particle.Kind.SPARK));
            }
        }
        if (boosting && spd > 100) {
            particles.add(new Particle(x, y, vx * 0.5, vy * 0.5, 0.2, 3, 0, new Color(255, 255, 255, 150), Particle.Kind.STREAK));
        }
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    void damage(double amount) {
        if (!alive || invuln > 0) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.2;
            for (int i = 0; i < 28; i++) {
                double a = Math.random() * Math.PI * 2, sp = 40 + Math.random() * 150;
                particles.add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.9, 5, 8,
                        i % 3 == 0 ? hull : new Color(240, 255, 255, 200), Particle.Kind.DUST));
            }
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 65;
        speed = vx = vy = 0;
        spinTimer = 0;
        invuln = 1.5;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.angleAt(idx);
    }

    void draw(Graphics2D g) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        Composite oc = g.getComposite();
        if (invuln > 0 && ((int) (animT * 12)) % 2 == 0) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        g.translate(x, y);
        g.rotate(angle + Math.sin(animT * 2.2) * 0.03);
        Path2D.Double hullP = new Path2D.Double();
        hullP.moveTo(27, 0);
        hullP.curveTo(16, -8, -8, -8, -18, -5.5);
        hullP.quadTo(-26, -3, -27, 0);
        hullP.quadTo(-26, 3, -18, 5.5);
        hullP.curveTo(-8, 8, 16, 8, 27, 0);
        hullP.closePath();
        g.setColor(new Color(0, 30, 40, 70));
        AffineTransform t2 = g.getTransform();
        g.translate(3, 4);
        g.fill(hullP);
        g.setTransform(t2);
        g.setPaint(new GradientPaint(0, -8, hull.brighter(), 0, 8, hull.darker()));
        g.fill(hullP);
        g.setColor(deckStripe);
        g.setStroke(new BasicStroke(2f));
        g.draw(new Line2D.Double(8, 0, 25, 0));
        g.draw(new Line2D.Double(-12, 0, -25, 0));
        g.setStroke(new BasicStroke(1f));
        g.setColor(hull.darker().darker());
        g.draw(hullP);
        g.setColor(new Color(30, 30, 34));
        g.fill(new Ellipse2D.Double(-9, -6, 16, 12));

        double sw = Math.sin(strokePhase) * 11, dip = Math.cos(strokePhase);
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(60, 60, 64));
        g.draw(new Line2D.Double(-1 + sw, -24, -1 - sw, 24));
        g.setStroke(new BasicStroke(1f));
        g.setColor(blade);
        double bl = 10, bw = 6 - 2 * dip;
        g.fill(new Ellipse2D.Double(-1 + sw - bw / 2, -24 - bl / 2 - 2, bw, bl));
        bw = 6 + 2 * dip;
        g.fill(new Ellipse2D.Double(-1 - sw - bw / 2, 24 - bl / 2 + 2, bw, bl));

        g.setColor(pfd);
        g.fill(new Ellipse2D.Double(-8, -7.5, 13, 15));
        g.setColor(new Color(230, 190, 150));
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-2, -5, -1 + sw * 0.4, -12));
        g.draw(new Line2D.Double(-2, 5, -1 - sw * 0.4, 12));
        g.setStroke(new BasicStroke(1f));
        g.setColor(helmet);
        g.fill(new Ellipse2D.Double(-5, -5, 10, 10));
        g.setColor(new Color(255, 255, 255, 140));
        g.fill(new Ellipse2D.Double(-2, -3, 4, 3));
        g.setTransform(old);
        g.setComposite(oc);
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(new Color(0, 0, 0, 120));
        g.drawString(label, (int) x - 5, (int) y - 23);
        g.setColor(Color.WHITE);
        g.drawString(label, (int) x - 6, (int) y - 24);
    }
}

class AIDriver {
    private final Kayak k;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer, lastProgress;

    AIDriver(Kayak k, Track track) { this.k = k; this.track = track; }

    InputState think(double dt, List<Rock> rocks, List<Whirlpool> pools, double currentHere) {
        InputState in = new InputState();
        int idx = track.nearestIndex(k.x, k.y);
        Point2D.Double target = track.centerline.get((idx + 15) % track.size());
        double diff = Util.normalizeAngle(Math.atan2(target.y - k.y, target.x - k.x) - k.angle);
        for (Rock r : rocks) {
            double dx = r.x - k.x, dy = r.y - k.y, d = Math.hypot(dx, dy);
            if (d < 85) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - k.angle);
                if (Math.abs(a) < 0.8) diff += a < 0 ? 0.5 : -0.5;
            }
        }
        for (Whirlpool w : pools) {
            double dx = w.x - k.x, dy = w.y - k.y, d = Math.hypot(dx, dy);
            if (d < w.radius + 70) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - k.angle);
                if (Math.abs(a) < 1.2) diff += a < 0 ? 0.6 : -0.6;
            }
        }
        in.steer = Util.clamp(diff * 1.7, -1, 1);
        Point2D.Double far = track.centerline.get((idx + 40) % track.size());
        double farDiff = Math.abs(Util.normalizeAngle(Math.atan2(far.y - k.y, far.x - k.x) - k.angle));
        double wanted = Kayak.MAX_SPEED * (1 - 0.5 * Util.clamp(farDiff / 0.9, 0, 1));
        in.throttle = Math.abs(diff) > 1.3 ? 0.25 : (k.speed > wanted + 30 ? -0.5 : 1.0);
        boostCooldown -= dt;
        if (boostCooldown <= 0 && in.throttle > 0.9 && (currentHere < -40 || Math.random() < 0.006) && k.boostFuel > 40) boostCooldown = 2.4;
        in.boost = boostCooldown > 1.2 && in.throttle > 0.9;
        stuckTimer += dt;
        if (k.unwrappedDistance > lastProgress + 40 || !k.alive) { lastProgress = k.unwrappedDistance; stuckTimer = 0; }
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            in.throttle = -1;
            in.steer = -in.steer;
            in.boost = false;
        } else if (stuckTimer > 2.5) {
            reverseTimer = 0.9;
            stuckTimer = 0;
        }
        return in;
    }
}

class GamePanel extends JPanel implements Runnable, KeyListener {
    static final int W = 1280, H = 720, TOTAL_LAPS = 3;
    enum State { MENU, COUNTDOWN, RACING, FINISHED }

    volatile State state = State.MENU;
    volatile boolean vsAI = true;
    private volatile boolean running = true;
    private volatile int pendingStart = 0;
    private final Set<Integer> keys = ConcurrentHashMap.newKeySet();

    Track track;
    volatile List<Kayak> riders = new ArrayList<>();
    final List<Rock> rocks = new ArrayList<>();
    final List<Whirlpool> pools = new ArrayList<>();
    final ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private double countdown, raceTime, time, finishGrace = -1;
    private BufferedImage staticLayer;
    private Thread thread;
    private double[] currentByIdx;
    private final double[] flowS = new double[260], flowOff = new double[260];
    private final double[][] birds = new double[3][4];
    private final double[][] clouds = new double[5][3];

    private static final double[][] SECTIONS = {
            { 0.06, 0.19, 175 }, { 0.27, 0.37, -120 }, { 0.45, 0.58, 160 }, { 0.68, 0.79, -130 }, { 0.86, 0.94, 140 } };
    private static final double BASE_FLOW = 35;

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        setupWorld();
    }

    private static List<Point2D.Double> catmullRom(double[][] pts, int perSeg) {
        List<Point2D.Double> out = new ArrayList<>();
        int n = pts.length;
        for (int i = 0; i < n; i++) {
            double[] p0 = pts[(i - 1 + n) % n], p1 = pts[i], p2 = pts[(i + 1) % n], p3 = pts[(i + 2) % n];
            for (int k = 0; k < perSeg; k++) {
                double t = k / (double) perSeg, t2 = t * t, t3 = t2 * t;
                double x = 0.5 * (2 * p1[0] + (-p0[0] + p2[0]) * t + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2 + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3);
                double y = 0.5 * (2 * p1[1] + (-p0[1] + p2[1]) * t + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2 + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3);
                out.add(new Point2D.Double(x, y));
            }
        }
        return out;
    }

    private void setupWorld() {
        double[][] ctrl = { { 230, 130 }, { 440, 110 }, { 650, 175 }, { 860, 110 }, { 1060, 120 }, { 1170, 215 }, { 1185, 360 }, { 1160, 500 },
                { 1080, 615 }, { 880, 625 }, { 690, 555 }, { 490, 630 }, { 280, 625 }, { 135, 550 }, { 105, 400 }, { 130, 240 } };
        track = new Track(catmullRom(ctrl, 60), 112, 700);
        int n = track.size();
        currentByIdx = new double[n];
        for (int i = 0; i < n; i++) {
            double f = i / (double) n, c = BASE_FLOW;
            for (double[] sec : SECTIONS) {
                double ramp = 0.025;
                double w = smooth((f - sec[0]) / ramp) * smooth((sec[1] - f) / ramp);
                c += (sec[2] - BASE_FLOW) * w;
            }
            currentByIdx[i] = c;
        }
        Random r = new Random(77);
        for (double[] sec : SECTIONS) {
            if (sec[2] < 0) continue;
            int a = (int) (sec[0] * n), b = (int) (sec[1] * n);
            for (int i = a + 10; i < b - 5; i += 22) {
                Point2D.Double p = track.pointAtOffset(i, (r.nextBoolean() ? 1 : -1) * (16 + r.nextDouble() * 26));
                rocks.add(new Rock(p.x, p.y, 9 + r.nextDouble() * 6, r));
            }
        }
        double[] poolFrac = { 0.23, 0.63, 0.82 };
        for (int i = 0; i < poolFrac.length; i++) pools.add(new Whirlpool((int) (poolFrac[i] * n), (i % 2 == 0 ? 1 : -1) * 22, i * 2.0));
        for (Whirlpool w : pools) w.update(0, track, 0);
        for (int i = 0; i < flowS.length; i++) { flowS[i] = r.nextDouble() * track.totalLength; flowOff[i] = (r.nextDouble() * 2 - 1) * track.halfWidth * 0.85; }
        for (double[] b : birds) { b[0] = 200 + r.nextDouble() * 880; b[1] = 150 + r.nextDouble() * 420; b[2] = 60 + r.nextDouble() * 60; b[3] = r.nextDouble() * 6; }
        for (double[] c : clouds) { c[0] = r.nextDouble() * W; c[1] = r.nextDouble() * H; c[2] = 120 + r.nextDouble() * 120; }
        buildStaticLayer();
    }

    private static double smooth(double v) {
        v = Util.clamp(v + 0.5, 0, 1);
        return v * v * (3 - 2 * v);
    }

    double currentAt(int idx) { return currentByIdx[((idx % track.size()) + track.size()) % track.size()]; }

    private void setupRace() {
        particles.clear();
        int si = 3;
        double ang = track.angleAt(si);
        Point2D.Double p1 = track.pointAtOffset(si, -25), p2 = track.pointAtOffset(si, 25);
        Kayak a = new Kayak(p1.x, p1.y, ang, new Color(240, 110, 30), new Color(255, 220, 90), new Color(220, 40, 50), new Color(250, 250, 250), new Color(30, 30, 30), "P1", particles);
        Kayak b = new Kayak(p2.x, p2.y, ang, new Color(60, 200, 120), new Color(20, 90, 60), new Color(250, 210, 40), new Color(40, 60, 160), new Color(240, 240, 240), vsAI ? "CPU" : "P2", particles);
        for (Kayak k : new Kayak[] { a, b }) {
            k.lastArcLen = track.progress(k.x, k.y);
            k.unwrappedDistance = k.lastArcLen;
        }
        List<Kayak> list = new ArrayList<>();
        list.add(a);
        list.add(b);
        ai = vsAI ? new AIDriver(b, track) : null;
        riders = list;
        countdown = 3.999;
        raceTime = 0;
        finishGrace = -1;
        state = State.COUNTDOWN;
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
            while (acc >= dt) { update(dt); acc -= dt; }
            repaint();
            long sleep = 16 - (System.nanoTime() - now) / 1_000_000;
            try { if (sleep > 0) Thread.sleep(sleep); } catch (InterruptedException ignored) {}
        }
    }

    private void update(double dt) {
        time += dt;
        int ps = pendingStart;
        if (ps != 0) {
            pendingStart = 0;
            if (ps == 1) vsAI = false;
            if (ps == 2) vsAI = true;
            setupRace();
        }
        int n = track.size();
        for (int i = 0; i < flowS.length; i++) {
            int idx = (int) (flowS[i] / track.totalLength * n) % n;
            flowS[i] += currentAt(idx) * dt;
            if (Math.random() < dt * 0.35) { flowS[i] = Math.random() * track.totalLength; flowOff[i] = (Math.random() * 2 - 1) * track.halfWidth * 0.85; }
            if (flowS[i] < 0) flowS[i] += track.totalLength;
            if (flowS[i] >= track.totalLength) flowS[i] -= track.totalLength;
        }
        for (Whirlpool w : pools) w.update(dt, track, time);
        for (double[] b : birds) b[3] += dt * 0.5;
        for (double[] c : clouds) { c[0] += 16 * dt; c[1] += 5 * dt; if (c[0] - c[2] > W) { c[0] = -c[2]; c[1] = Math.random() * H; } }
        if (Math.random() < 0.5) {

            double[] sec = SECTIONS[(int) (Math.random() * SECTIONS.length)];
            if (sec[2] > 0) {
                int i = (int) ((sec[0] + Math.random() * (sec[1] - sec[0])) * n);
                Point2D.Double p = track.pointAtOffset(i, (Math.random() * 2 - 1) * track.halfWidth * 0.8);
                Point2D.Double tg = track.tangent(i);
                particles.add(new Particle(p.x, p.y, tg.x * 60, tg.y * 60, 0.9, 4, 9, new Color(255, 255, 255, 90), Particle.Kind.DUST));
            }
        }
        if (state == State.COUNTDOWN) {
            countdown -= dt;
            if (countdown <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        }
        particles.update(dt);
    }

    private void updateRace(double dt) {
        raceTime += dt;
        List<Kayak> rs = riders;
        Kayak p1 = rs.get(0), p2 = rs.get(1);
        InputState in1 = new InputState();
        in1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        in1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        in1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState in2;
        if (vsAI) in2 = ai.think(dt, rocks, pools, currentAt(track.nearestIndex(p2.x, p2.y)));
        else {
            in2 = new InputState();
            in2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            in2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            in2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        InputState[] ins = { in1, in2 };
        for (int i = 0; i < 2; i++) {
            Kayak k = rs.get(i);
            int idx = track.nearestIndex(k.x, k.y);
            double c = currentAt(idx);
            Point2D.Double tg = track.tangent(idx);
            double cvx = tg.x * c, cvy = tg.y * c;
            for (Whirlpool w : pools) {
                double dx = w.x - k.x, dy = w.y - k.y, d = Math.hypot(dx, dy);
                if (d < w.radius && d > 1e-3 && k.alive && k.poolImmunity <= 0) {
                    double f = 1 - d / w.radius;
                    cvx += dx / d * 150 * f - dy / d * 130 * f;
                    cvy += dy / d * 150 * f + dx / d * 130 * f;
                    k.angle -= 2.2 * f * dt;
                    if (d < w.core && k.spinTimer <= 0) {
                        k.spinOut(0.9);
                        k.damage(6);
                        k.poolImmunity = 3.2;
                        Point2D.Double ej = track.tangent(track.nearestIndex(w.x, w.y));
                        k.vx += ej.x * 180; k.vy += ej.y * 180;
                        for (int q = 0; q < 12; q++) {
                            double a = Math.random() * Math.PI * 2;
                            particles.add(new Particle(w.x, w.y, Math.cos(a) * 90, Math.sin(a) * 90, 0.6, 4, 5, new Color(220, 255, 255, 200), Particle.Kind.DUST));
                        }
                    }
                }
            }
            k.update(dt, ins[i], track, cvx, cvy, c);
        }
        resolveBoats(p1, p2);
        for (Kayak k : rs) {
            if (!k.alive) continue;
            for (Rock r : rocks) {
                double dx = k.x - r.x, dy = k.y - r.y, d = Math.hypot(dx, dy), min = k.radius() + r.radius;
                if (d < min && d > 1e-4) {
                    double nx = dx / d, ny = dy / d;
                    k.x += nx * (min - d); k.y += ny * (min - d);
                    double vn = k.vx * nx + k.vy * ny;
                    if (vn < 0) { k.vx -= 1.5 * vn * nx; k.vy -= 1.5 * vn * ny; }
                    k.damage(Math.abs(k.speed) * 0.03 + 1.5);
                    k.speed *= 0.5;
                    if (Math.abs(vn) > 140) k.spinOut(0.4);
                    for (int q = 0; q < 6; q++) {
                        double a = Math.random() * Math.PI * 2;
                        particles.add(new Particle(r.x + nx * r.radius, r.y + ny * r.radius, Math.cos(a) * 100, Math.sin(a) * 100, 0.4, 3, 1, Color.WHITE, Particle.Kind.SPARK));
                    }
                }
            }
            if (k.justLapped && !k.finished) {
                Point2D.Double sp = track.centerline.get(0);
                particles.confetti(sp.x, sp.y);
            }
            if (!k.finished && k.lap >= TOTAL_LAPS) { k.finished = true; k.finishTime = raceTime; }
        }
        if (p1.finished && p2.finished) state = State.FINISHED;
        else if ((p1.finished || p2.finished) && finishGrace < 0) finishGrace = 15;
        if (finishGrace > 0) {
            finishGrace -= dt;
            if (finishGrace <= 0) state = State.FINISHED;
        }
    }

    private void resolveBoats(Kayak a, Kayak b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = a.radius() + b.radius();
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
            a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
            double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
            a.vx -= nx * rel * 0.35; a.vy -= ny * rel * 0.35;
            b.vx += nx * rel * 0.35; b.vy += ny * rel * 0.35;
            if (rel > 120) { a.damage(rel * 0.03); b.damage(rel * 0.03); }
        }
    }

    String debugStatus() {
        StringBuilder sb = new StringBuilder("state=" + state);
        for (Kayak k : riders) sb.append(String.format(" [%s lap=%d dist=%.0f hp=%.0f x=%.0f y=%.0f off=%.1fs]", k.label, k.lap, k.unwrappedDistance, k.health, k.x, k.y, k.offRoadTime));
        return sb.toString();
    }

    private void buildStaticLayer() {
        staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setPaint(new GradientPaint(0, 0, new Color(214, 140, 86), W, H, new Color(190, 104, 62)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(3);
        for (int i = 0; i < 900; i++) {
            g.setColor(new Color(150 + r.nextInt(60), 80 + r.nextInt(40), 50 + r.nextInt(20), 60));
            double x = r.nextDouble() * W, y = r.nextDouble() * H, s = 2 + r.nextDouble() * 6;
            g.fill(new Ellipse2D.Double(x, y, s, s * 0.6));
        }
        for (int i = 0; i < 70; i++) {
            double x = r.nextDouble() * W, y = r.nextDouble() * H, s = 5 + r.nextDouble() * 7;
            g.setColor(new Color(0, 0, 0, 40));
            g.fill(new Ellipse2D.Double(x + 2, y + 2, s, s));
            g.setColor(new Color(120 + r.nextInt(30), 140 + r.nextInt(30), 90));
            g.fill(new Ellipse2D.Double(x, y, s, s));
        }

        Path2D.Double center = track.pathAtOffset(0);
        double[] steps = { 210, 170, 135, 105, 82, 64 };
        Color[] cols = { new Color(201, 120, 72), new Color(186, 102, 60), new Color(168, 88, 52), new Color(146, 74, 46), new Color(120, 60, 40), new Color(96, 50, 36) };
        for (int i = 0; i < steps.length; i++) {
            float w = (float) (2 * (track.halfWidth + steps[i] - 64 + 26));
            g.setStroke(new BasicStroke(w + 6, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(60, 26, 16, 90));
            AffineTransform at = g.getTransform();
            g.translate(4, 5);
            g.draw(center);
            g.setTransform(at);
            g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(cols[i]);
            g.draw(center);
        }

        g.setStroke(new BasicStroke(1f));
        for (int k = 0; k < 7; k++) {
            g.setColor(new Color(240, 180, 130, 40));
            double off = track.halfWidth + 30 + k * 22;
            g.draw(track.pathAtOffset(off));
            g.draw(track.pathAtOffset(-off));
        }

        g.setStroke(new BasicStroke((float) (2 * (track.halfWidth + 26)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(176, 150, 118));
        g.draw(center);
        g.setStroke(new BasicStroke((float) (2 * (track.halfWidth + 6)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(130, 120, 100));
        g.draw(center);
        g.setStroke(new BasicStroke((float) (2 * track.halfWidth), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(36, 128, 138));
        g.draw(center);
        g.setStroke(new BasicStroke((float) (track.halfWidth * 1.1), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(24, 104, 118));
        g.draw(center);
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i < 260; i++) {
            int idx = r.nextInt(track.size());
            Point2D.Double p = track.pointAtOffset(idx, (r.nextBoolean() ? 1 : -1) * (track.halfWidth + 3 + r.nextDouble() * 18));
            g.setColor(new Color(150 + r.nextInt(40), 130 + r.nextInt(30), 110, 200));
            g.fill(new Ellipse2D.Double(p.x - 2, p.y - 2, 3 + r.nextDouble() * 3, 3));
        }

        int n = track.size();
        for (double[] sec : SECTIONS) {
            for (int i = (int) (sec[0] * n); i < (int) (sec[1] * n); i += 3) {
                Point2D.Double p = track.centerline.get(i);
                Color c = sec[2] > 0 ? new Color(200, 240, 240, 28) : new Color(10, 50, 70, 40);
                g.setColor(c);
                g.fill(new Ellipse2D.Double(p.x - track.halfWidth * 0.9, p.y - track.halfWidth * 0.9, track.halfWidth * 1.8, track.halfWidth * 1.8));
            }
        }

        Point2D.Double a = track.pointAtOffset(0, -track.halfWidth - 8), b = track.pointAtOffset(0, track.halfWidth + 8);
        g.setColor(new Color(250, 250, 240));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 6, 5 }, 0));
        g.draw(new Line2D.Double(a, b));
        g.setStroke(new BasicStroke(1f));
        for (int k = 0; k <= 8; k++) {
            double f = k / 8.0;
            g.setColor(k % 2 == 0 ? new Color(230, 40, 40) : Color.WHITE);
            g.fill(new Ellipse2D.Double(a.x + (b.x - a.x) * f - 4, a.y + (b.y - a.y) * f - 4, 8, 8));
        }
        g.dispose();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(staticLayer, 0, 0, null);
        drawWater(g);
        for (Whirlpool w : pools) w.draw(g);
        for (Rock rk : rocks) rk.draw(g, time);
        particles.draw(g);
        List<Kayak> rs = riders;
        for (Kayak k : rs) k.draw(g);
        drawSky(g);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, rs); drawCountdown(g); break;
            case RACING: drawHud(g, rs); break;
            case FINISHED: drawHud(g, rs); drawFinish(g, rs); break;
        }
    }

    private void drawWater(Graphics2D g) {
        int n = track.size();
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < flowS.length; i++) {
            int idx = (int) (flowS[i] / track.totalLength * n) % n;
            double c = currentAt(idx);
            Point2D.Double p = track.pointAtOffset(idx, flowOff[i]);
            Point2D.Double tg = track.tangent(idx);
            double len = 6 + Math.abs(c) * 0.09;
            double sgn = Math.signum(c);
            g.setColor(c > 100 ? new Color(255, 255, 255, 150) : c < 0 ? new Color(150, 210, 230, 110) : new Color(200, 240, 245, 90));
            g.draw(new Line2D.Double(p.x, p.y, p.x - tg.x * len * sgn, p.y - tg.y * len * sgn));
        }
        g.setStroke(new BasicStroke(1f));

        for (double[] sec : SECTIONS) {
            int a = (int) (sec[0] * n), b = (int) (sec[1] * n);
            for (int i = a + 4; i < b - 2; i += 9) {
                Point2D.Double tg = track.tangent(i);
                double ang = Math.atan2(tg.y, tg.x);
                Point2D.Double p = track.centerline.get(i);
                AffineTransform at = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(ang);
                if (sec[2] > 0) {
                    double pulse = 0.5 + 0.5 * Math.sin(time * 6 + i * 0.7);
                    g.setColor(new Color(255, 255, 255, (int) (60 + 90 * pulse)));
                    g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Arc2D.Double(-10, -track.halfWidth * 0.8, 20, track.halfWidth * 1.6, 70, 40 + 40 * pulse, Arc2D.OPEN));
                    g.draw(new Arc2D.Double(-10, -track.halfWidth * 0.8, 20, track.halfWidth * 1.6, 250 - 40 * pulse, 40 + 40 * pulse, Arc2D.OPEN));
                } else if ((i - a) % 27 == 4) {
                    double drift = (time * 30) % 18;
                    g.setColor(new Color(255, 120, 90, 70));
                    g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D.Double ch = new Path2D.Double();
                    ch.moveTo(-drift + 6, -14); ch.lineTo(-drift - 4, 0); ch.lineTo(-drift + 6, 14);
                    g.draw(ch);
                }
                g.setStroke(new BasicStroke(1f));
                g.setTransform(at);
            }
        }

        for (int i = 0; i < 30; i++) {
            int idx = (i * 97 + (int) (time * 3)) % n;
            Point2D.Double p = track.pointAtOffset(idx, Math.sin(i * 1.7) * track.halfWidth * 0.7);
            double tw = Math.max(0, Math.sin(time * 4 + i * 1.3));
            g.setColor(new Color(255, 255, 230, (int) (160 * tw)));
            g.fill(new Ellipse2D.Double(p.x - 1.5, p.y - 1.5, 3, 3));
        }
    }

    private void drawSky(Graphics2D g) {

        for (int i = 0; i < 4; i++) {
            double x = 120 + i * 330 + Math.sin(time * 0.2 + i) * 30;
            Path2D.Double ray = new Path2D.Double();
            ray.moveTo(x, 0); ray.lineTo(x + 90, 0); ray.lineTo(x + 320, H); ray.lineTo(x + 180, H); ray.closePath();
            g.setColor(new Color(255, 230, 170, 14));
            g.fill(ray);
        }

        for (double[] b : birds) {
            double ang = b[3], bx = b[0] + Math.cos(ang) * b[2], by = b[1] + Math.sin(ang) * b[2];
            double flap = Math.sin(time * 4 + b[3] * 3) * 3;
            drawBird(g, bx + 30, by + 40, ang + Math.PI / 2, flap, new Color(40, 15, 5, 60));
            drawBird(g, bx, by, ang + Math.PI / 2, flap, new Color(60, 40, 30));
        }

        for (double[] c : clouds) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(c[0], c[1]), (float) c[2], new float[] { 0f, 1f },
                    new Color[] { new Color(40, 20, 30, 40), new Color(40, 20, 30, 0) }));
            g.fill(new Ellipse2D.Double(c[0] - c[2], c[1] - c[2], c[2] * 2, c[2] * 2));
        }
    }

    private void drawBird(Graphics2D g, double x, double y, double ang, double flap, Color c) {
        AffineTransform at = g.getTransform();
        g.translate(x, y);
        g.rotate(ang);
        g.setColor(c);
        Path2D.Double p = new Path2D.Double();
        p.moveTo(0, -6); p.quadTo(-8, -2 + flap, -18, 2 + flap); p.lineTo(-4, 3); p.lineTo(0, 8);
        p.lineTo(4, 3); p.lineTo(18, 2 + flap); p.quadTo(8, -2 + flap, 0, -6);
        g.fill(p);
        g.setTransform(at);
    }

    private void centerText(Graphics2D g, String s, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        FontMetrics fm = g.getFontMetrics();
        g.setColor(new Color(0, 0, 0, 150));
        g.drawString(s, (W - fm.stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(10, 50, 60, 200), 0, H, new Color(110, 40, 20, 200)));
        g.fillRect(0, 0, W, H);
        double bob = Math.sin(time * 1.8) * 5;
        g.setFont(new Font("SansSerif", Font.BOLD, 72));
        shadowText(g, "WHITEWATER KAYAK", (int) (200 + bob), new Color(120, 230, 230));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "EXTREME SPORTS RACING #10  —  Red Canyon Rapids", 245, new Color(255, 220, 190));
        g.setFont(new Font("SansSerif", Font.PLAIN, 17));
        shadowText(g, "Race the river loop. White rapids carry you forward; red-chevron eddies push you back.", 300, Color.WHITE);
        shadowText(g, "Stay clear of the spinning whirlpools — they drag you in and spin you around.", 326, new Color(160, 240, 240));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        shadowText(g, "[1]  Two Players          [2]  Vs Computer", 400, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W paddle, S back-paddle, A/D steer, SPACE sprint strokes", 450, new Color(255, 180, 120));
        shadowText(g, "P2: Arrow keys, ENTER sprint", 476, new Color(140, 240, 170));
        shadowText(g, "3 laps  ·  ESC quits", 530, new Color(230, 230, 230));
    }

    private void drawCountdown(Graphics2D g) {
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        double frac = countdown - Math.floor(countdown);
        g.setFont(new Font("SansSerif", Font.BOLD, (int) (90 + 40 * frac)));
        shadowText(g, txt, H / 2 + 30, new Color(140, 240, 240));
    }

    private void drawHud(Graphics2D g, List<Kayak> rs) {
        if (rs.size() < 2) return;
        drawRiderHud(g, rs.get(0), 14);
        drawRiderHud(g, rs.get(1), W - 244);
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRoundRect(W / 2 - 150, 8, 300, 30, 14, 14);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        Kayak lead = rs.get(0).unwrappedDistance >= rs.get(1).unwrappedDistance ? rs.get(0) : rs.get(1);
        centerText(g, String.format("TIME %6.1fs   LEAD %s", raceTime, lead.label), 29);
        if (finishGrace > 0) {
            g.setColor(new Color(255, 220, 90));
            centerText(g, String.format("Finish closes in %.0fs", finishGrace), 58);
        }
    }

    private void drawRiderHud(Graphics2D g, Kayak k, int x) {
        int y = 6;
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(x, y, 230, 86, 12, 12);
        g.setColor(k.hull);
        g.fillRoundRect(x, y, 8, 86, 6, 6);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 14));
        String lapTxt = k.finished ? String.format("DONE %.1fs", k.finishTime) : "LAP " + Math.min(k.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(k.label + "  " + lapTxt, x + 16, y + 18);
        g.drawString(String.format("%3.0f km/h", Math.abs(k.speed) * 0.08), x + 142, y + 18);
        g.setFont(new Font("Monospaced", Font.PLAIN, 10));
        g.drawString("HULL", x + 16, y + 36);
        g.drawString("SPRINT", x + 16, y + 54);
        double hp = Util.clamp(k.health / 100, 0, 1);
        g.setColor(new Color(50, 50, 50));
        g.fillRoundRect(x + 64, y + 28, 154, 9, 6, 6);
        g.fillRoundRect(x + 64, y + 46, 154, 9, 6, 6);
        g.setColor(hp > 0.5 ? new Color(110, 220, 110) : hp > 0.25 ? new Color(250, 180, 50) : new Color(240, 70, 60));
        g.fillRoundRect(x + 64, y + 28, (int) (154 * hp), 9, 6, 6);
        g.setColor(new Color(90, 220, 240));
        g.fillRoundRect(x + 64, y + 46, (int) (154 * Util.clamp(k.boostFuel / 100, 0, 1)), 9, 6, 6);
        double c = k.currentFelt;
        String ctxt = c > 90 ? "RAPIDS  >>" : c < -40 ? "EDDY  <<" : "CALM  >";
        g.setColor(c > 90 ? new Color(200, 255, 255) : c < -40 ? new Color(255, 140, 110) : new Color(200, 220, 220));
        g.setFont(new Font("Monospaced", Font.BOLD, 12));
        g.drawString("CURRENT " + ctxt, x + 16, y + 76);
        if (!k.alive) { g.setColor(new Color(255, 120, 100)); g.drawString("CAPSIZED!", x + 160, y + 76); }
        else if (k.spinTimer > 0) { g.setColor(new Color(255, 200, 100)); g.drawString("SPINNING", x + 160, y + 76); }
    }

    private void drawFinish(Graphics2D g, List<Kayak> rs) {
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRect(0, 0, W, H);
        Kayak a = rs.get(0), b = rs.get(1);
        Kayak win = (a.finished && b.finished) ? (a.finishTime <= b.finishTime ? a : b) : (a.finished ? a : b);
        g.setFont(new Font("SansSerif", Font.BOLD, 60));
        shadowText(g, "RACE OVER", H / 2 - 80, new Color(140, 240, 240));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, win.label + " WINS!  " + String.format("%.1fs", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        for (int i = 0; i < 2; i++) {
            Kayak k = rs.get(i);
            shadowText(g, k.label + ": " + (k.finished ? String.format("%.1fs", k.finishTime) : "DNF") + String.format("   (beached %.1fs)", k.offRoadTime), H / 2 + 25 + i * 26, new Color(230, 230, 230));
        }
        shadowText(g, "R = rematch    M = menu", H / 2 + 100, new Color(255, 220, 150));
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int k = e.getKeyCode();
        keys.add(k);
        if (state == State.MENU) {
            if (k == KeyEvent.VK_1) pendingStart = 1;
            if (k == KeyEvent.VK_2) pendingStart = 2;
        } else if (state == State.FINISHED) {
            if (k == KeyEvent.VK_R) pendingStart = 3;
            if (k == KeyEvent.VK_M) state = State.MENU;
        }
        if (k == KeyEvent.VK_ESCAPE) System.exit(0);
    }

    @Override public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }
    @Override public void keyTyped(KeyEvent e) {}
}
