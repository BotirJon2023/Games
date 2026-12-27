import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame11 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Wingsuit Canyon Run - Extreme Sports Racing #11");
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

class Ring {
    final int idx;
    final double x, y, ang, off;
    double cooldown, pop;

    Ring(Track t, int idx, double off) {
        this.idx = idx;
        this.off = off;
        Point2D.Double p = t.pointAtOffset(idx, off);
        x = p.x; y = p.y;
        ang = t.angleAt(idx);
    }

    boolean active() { return cooldown <= 0; }

    void update(double dt) {
        if (cooldown > 0) cooldown -= dt;
        if (pop > 0) pop -= dt;
    }

    void draw(Graphics2D g, double time) {
        AffineTransform at = g.getTransform();
        double bob = Math.sin(time * 2 + idx) * 3;
        g.translate(x, y + bob);
        g.rotate(ang);
        if (!active()) {
            double grow = Util.clamp(1 - cooldown / 4.0, 0, 1);
            g.setColor(new Color(255, 220, 120, (int) (50 * grow)));
            g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 3, 4 }, 0));
            g.draw(new Ellipse2D.Double(-6, -24, 12, 48));
            if (pop > 0) {
                double r = 24 + (0.6 - pop) * 90;
                g.setStroke(new BasicStroke(3f));
                g.setColor(new Color(255, 230, 140, (int) (255 * pop / 0.6)));
                g.draw(new Ellipse2D.Double(-r * 0.3, -r, r * 0.6, r * 2));
            }
            g.setStroke(new BasicStroke(1f));
            g.setTransform(at);
            return;
        }
        g.setColor(new Color(60, 20, 10, 60));
        g.setStroke(new BasicStroke(6f));
        g.draw(new Ellipse2D.Double(-3, -20, 12, 48));
        g.setStroke(new BasicStroke(6f));
        g.setColor(new Color(220, 150, 30));
        g.draw(new Ellipse2D.Double(-6, -24, 12, 48));
        g.setStroke(new BasicStroke(2.5f));
        g.setColor(new Color(255, 235, 140));
        g.draw(new Ellipse2D.Double(-6, -24, 12, 48));
        double sh = (time * 2.2 + idx) % 1.0;
        g.setColor(new Color(255, 255, 255, 230));
        g.fill(new Ellipse2D.Double(-3 + Math.sin(sh * Math.PI * 2) * 5, -26 + sh * 48, 5, 5));
        g.setStroke(new BasicStroke(1f));
        g.setTransform(at);
    }
}

class Thermal {
    final double x, y, radius;
    final double period, phase;
    double t;

    Thermal(double x, double y, double radius, double period, double phase) {
        this.x = x; this.y = y; this.radius = radius; this.period = period; this.phase = phase;
    }

    void update(double dt) { t += dt; }

    double strength() {
        double c = ((t + phase) % period) / period;
        if (c < 0.7) return Util.clamp(c / 0.08, 0, 1) * Util.clamp((0.7 - c) / 0.08, 0, 1);
        return 0;
    }

    void draw(Graphics2D g) {
        double s = strength();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) radius, new float[] { 0f, 1f },
                new Color[] { new Color(255, 200, 120, (int) (20 + 60 * s)), new Color(255, 200, 120, 0) }));
        g.fill(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2));
        g.setStroke(new BasicStroke(1.6f));
        for (int i = 0; i < 4; i++) {
            double f = ((t * 0.6 + i / 4.0) % 1.0);
            double r = radius * (0.15 + f * 0.85);
            double wob = Math.sin(t * 9 + i * 2) * 2.5;
            g.setColor(new Color(255, 240, 200, (int) ((1 - f) * 170 * (0.15 + 0.85 * s))));
            g.draw(new Ellipse2D.Double(x - r + wob, y - r - wob, r * 2, r * 2));
        }
        g.setStroke(new BasicStroke(1f));
        if (s > 0.5) {
            g.setColor(new Color(255, 250, 220, (int) (120 * s)));
            for (int i = 0; i < 6; i++) {
                double a = t * 1.5 + i;
                double r = radius * 0.6 * ((t * 0.8 + i * 0.17) % 1.0);
                g.fill(new Ellipse2D.Double(x + Math.cos(a) * r - 1.5, y + Math.sin(a) * r - 1.5, 3, 3));
            }
        }
    }
}

class Spire {
    final double x, y, radius;

    Spire(double x, double y, double radius) { this.x = x; this.y = y; this.radius = radius; }

    void draw(Graphics2D g) {
        Path2D.Double sh = new Path2D.Double();
        sh.moveTo(x - radius * 0.8, y);
        sh.lineTo(x + radius * 3.5, y + radius * 2.6);
        sh.lineTo(x + radius * 3.8, y + radius * 1.4);
        sh.lineTo(x + radius * 0.8, y - radius * 0.2);
        sh.closePath();
        g.setColor(new Color(30, 8, 20, 90));
        g.fill(sh);
        g.setColor(new Color(150, 62, 38));
        g.fill(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2));
        g.setColor(new Color(196, 96, 58));
        g.fill(new Ellipse2D.Double(x - radius * 0.8, y - radius * 0.9, radius * 1.4, radius * 1.4));
        g.setColor(new Color(222, 140, 90));
        g.fill(new Ellipse2D.Double(x - radius * 0.5, y - radius * 0.6, radius * 0.7, radius * 0.6));
        g.setColor(new Color(100, 40, 26));
        g.draw(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2));
    }
}

class Flyer {
    double x, y, angle, vx, vy, speed = 150;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped;
    double respawnTimer, spinTimer, invuln, finishTime = -1, offRoadTime, burstTimer, thermalCooldown;
    int lap;
    double lastArcLen, unwrappedDistance;
    double animT, smokeTimer, lastThrottle;
    final Color suit, wing, helmet, smoke;
    final String label;
    final ParticleSystem particles;

    static final double MAX_SPEED = 400, MIN_SPEED = 110, ACCEL = 190, FLARE = 260, DRAG = 40;
    static final double TURN_RATE = 2.6, GRIP = 5.0, BOOST_MULT = 1.35, BURST_MULT = 1.3, RADIUS = 15;

    Flyer(double x, double y, double angle, Color suit, Color wing, Color helmet, Color smoke, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.suit = suit; this.wing = wing; this.helmet = helmet; this.smoke = smoke;
        this.label = label; this.particles = ps;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track) {
        justLapped = false;
        animT += dt;
        if (invuln > 0) invuln -= dt;
        if (burstTimer > 0) burstTimer -= dt;
        if (thermalCooldown > 0) thermalCooldown -= dt;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        int ni = track.nearestIndex(x, y);
        Point2D.Double c = track.centerline.get(ni);
        double dist = c.distance(x, y);
        boolean inGorge = dist < track.halfWidth;
        if (!inGorge && !finished) offRoadTime += dt;
        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 4.5 * dt;
            speed = Math.max(MIN_SPEED, speed * Math.pow(0.5, dt));
            boosting = false;
        } else {
            applyControls(dt, finished ? new InputState() : in);
        }
        if (finished) speed = Math.max(MIN_SPEED, speed * Math.pow(0.4, dt));
        if (!inGorge) {
            speed = Math.max(MIN_SPEED, speed - 260 * dt);
            if (!finished) damage(8 * dt);
            if (Math.random() < 0.3) {
                particles.add(new Particle(x, y, (Math.random() - 0.5) * 60, (Math.random() - 0.5) * 60, 0.5, 4, 8,
                        new Color(200, 120, 80, 150), Particle.Kind.DUST));
            }
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double blend = Util.clamp(GRIP * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        double wall = track.halfWidth + 22;
        double dx = x - c.x, dy = y - c.y, d = Math.hypot(dx, dy);
        if (d > wall) {
            double nx = dx / d, ny = dy / d;
            x = c.x + nx * wall; y = c.y + ny * wall;
            double vn = vx * nx + vy * ny;
            if (vn > 0) { vx -= 1.5 * vn * nx; vy -= 1.5 * vn * ny; }
            Point2D.Double tg = track.tangent(ni);
            double want = Math.atan2(tg.y, tg.x);
            angle += Util.normalizeAngle(want - angle) * Util.clamp(3 * dt, 0, 1);
        }
        x = Util.clamp(x, 6, 1274);
        y = Util.clamp(y, 6, 714);

        double s = track.cumulativeLength[track.nearestIndex(x, y)];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        if (Math.abs(delta) > 120) delta = 0;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;

        if (boosting) boostFuel = Math.max(0, boostFuel - 36 * dt);
        else boostFuel = Math.min(100, boostFuel + 6 * dt);
        emitTrails(dt);
    }

    private void applyControls(double dt, InputState in) {
        lastThrottle = in.throttle;
        boosting = in.boost && boostFuel > 5;
        double mult = (boosting ? BOOST_MULT : 1.0) * (burstTimer > 0 ? BURST_MULT : 1.0);
        double top = MAX_SPEED * mult;
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? 1.6 : 1.0) * (burstTimer > 0 ? 1.5 : 1.0) * dt;
        else if (in.throttle < -0.05) speed -= FLARE * dt;
        else speed -= DRAG * dt;
        if (speed > top) speed = Math.max(top, speed - 300 * dt);
        speed = Math.max(MIN_SPEED, speed);
        double sf = Util.clamp(speed / 170, 0.5, 1.0) * (in.throttle < -0.05 ? 1.25 : 1.0);
        angle += in.steer * TURN_RATE * dt * sf;
    }

    private void emitTrails(double dt) {
        smokeTimer -= dt;
        if (smokeTimer > 0) return;
        smokeTimer = 0.035;
        double bx = x - Math.cos(angle) * 20, by = y - Math.sin(angle) * 20;
        particles.add(new Particle(bx, by, -vx * 0.05 + (Math.random() - 0.5) * 12, -vy * 0.05 + (Math.random() - 0.5) * 12, 1.1,
                4, 11, Util.alpha(smoke, boosting ? 150 : 90), Particle.Kind.DUST));
        if (boosting || burstTimer > 0) {
            for (int side = -1; side <= 1; side += 2) {
                double px = x - Math.sin(angle) * 20 * side, py = y + Math.cos(angle) * 20 * side;
                particles.add(new Particle(px, py, vx * 0.7, vy * 0.7, 0.22, 3, 0, new Color(255, 255, 255, 170), Particle.Kind.STREAK));
            }
        }
    }

    void collectRing() {
        boostFuel = Math.min(100, boostFuel + 40);
        speed += 40;
        for (int i = 0; i < 16; i++) {
            double a = Math.random() * Math.PI * 2, sp = 60 + Math.random() * 100;
            particles.add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.6, 4, -4, new Color(255, 220, 90), Particle.Kind.STAR));
        }
    }

    void thermalBurst() {
        burstTimer = 1.7;
        thermalCooldown = 3.0;
        speed += 110;
        for (int i = 0; i < 12; i++) {
            double a = Math.random() * Math.PI * 2;
            particles.add(new Particle(x, y, Math.cos(a) * 70, Math.sin(a) * 70, 0.7, 6, 10, new Color(255, 210, 140, 160), Particle.Kind.DUST));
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
            for (int i = 0; i < 30; i++) {
                double a = Math.random() * Math.PI * 2, sp = 40 + Math.random() * 160;
                particles.add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.9, 5, 7,
                        i % 2 == 0 ? wing : new Color(220, 220, 220, 200), Particle.Kind.DUST));
            }
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 65;
        speed = 150;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.angleAt(idx);
        vx = Math.cos(angle) * speed; vy = Math.sin(angle) * speed;
        spinTimer = 0;
        invuln = 1.8;
    }

    void draw(Graphics2D g) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        Composite oc = g.getComposite();
        double bank = Util.clamp(Util.normalizeAngle(Math.atan2(vy, vx) - angle) * 2, -0.5, 0.5);
        g.translate(x + 26, y + 34);
        g.rotate(angle);
        g.scale(0.8, 0.8 * (1 - Math.abs(bank) * 0.4));
        g.setColor(new Color(40, 10, 20, 70));
        g.fill(wingShape(boosting));
        g.setTransform(old);
        if (invuln > 0 && ((int) (animT * 12)) % 2 == 0) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        g.translate(x, y);
        g.rotate(angle);
        g.scale(1, 1 - Math.abs(bank) * 0.35);
        Path2D.Double w = wingShape(boosting);
        g.setPaint(new GradientPaint(0, -24, wing, 0, 24, wing.darker()));
        g.fill(w);
        g.setColor(Util.alpha(Color.WHITE, 120));
        g.setStroke(new BasicStroke(2f));
        g.draw(new Line2D.Double(4, -6, -6, boosting ? -13 : -19));
        g.draw(new Line2D.Double(4, 6, -6, boosting ? 13 : 19));
        g.setStroke(new BasicStroke(1f));
        g.setColor(wing.darker().darker());
        g.draw(w);
        g.setColor(suit);
        g.fill(new Ellipse2D.Double(-12, -5.5, 25, 11));
        g.setColor(new Color(20, 20, 24));
        g.fill(new RoundRectangle2D.Double(-9, -4, 9, 8, 3, 3));
        g.setColor(helmet);
        g.fill(new Ellipse2D.Double(10, -5.5, 11, 11));
        g.setColor(new Color(40, 60, 90));
        g.fill(new Arc2D.Double(10, -5.5, 11, 11, -60, 120, Arc2D.CHORD));
        g.setColor(new Color(255, 255, 255, 150));
        g.fill(new Ellipse2D.Double(13, -3.5, 3, 2.5));
        g.setTransform(old);
        g.setComposite(oc);
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(new Color(0, 0, 0, 130));
        g.drawString(label, (int) x - 5, (int) y - 25);
        g.setColor(Color.WHITE);
        g.drawString(label, (int) x - 6, (int) y - 26);
    }

    private Path2D.Double wingShape(boolean tucked) {
        double span = tucked ? 15 : 24, flap = Math.sin(animT * 22) * 1.4;
        Path2D.Double p = new Path2D.Double();
        p.moveTo(9, -5);
        p.quadTo(4, -span * 0.7, 1, -span - flap);
        p.quadTo(-8, -span * 0.75 - flap, -16, -8);
        p.lineTo(-25, -3);
        p.quadTo(-28 + flap, 0, -25, 3);
        p.lineTo(-16, 8);
        p.quadTo(-8, span * 0.75 + flap, 1, span + flap);
        p.quadTo(4, span * 0.7, 9, 5);
        p.closePath();
        return p;
    }
}

class AIDriver {
    private final Flyer f;
    private final Track track;
    private double boostCooldown;

    AIDriver(Flyer f, Track track) { this.f = f; this.track = track; }

    InputState think(double dt, List<Ring> rings, List<Thermal> thermals, List<Spire> spires) {
        InputState in = new InputState();
        int idx = track.nearestIndex(f.x, f.y);
        Point2D.Double target = track.centerline.get((idx + 13) % track.size());
        double tx = target.x, ty = target.y;
        for (Ring r : rings) {
            if (!r.active()) continue;
            double dx = r.x - f.x, dy = r.y - f.y, d = Math.hypot(dx, dy);
            double a = Util.normalizeAngle(Math.atan2(dy, dx) - f.angle);
            if (d < 170 && d > 20 && Math.abs(a) < 0.4) { tx = r.x; ty = r.y; break; }
        }
        double diff = Util.normalizeAngle(Math.atan2(ty - f.y, tx - f.x) - f.angle);
        for (Spire s : spires) {
            double dx = s.x - f.x, dy = s.y - f.y, d = Math.hypot(dx, dy);
            if (d < 140) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - f.angle);
                if (Math.abs(a) < 0.9) diff += a < 0 ? 0.8 : -0.8;
            }
        }
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        Point2D.Double far = track.centerline.get((idx + 42) % track.size());
        double farDiff = Math.abs(Util.normalizeAngle(Math.atan2(far.y - f.y, far.x - f.x) - f.angle));
        double wanted = Flyer.MAX_SPEED * (1 - 0.65 * Util.clamp(farDiff / 0.7, 0, 1));
        in.throttle = f.speed > wanted + 30 ? -1 : 1;
        boostCooldown -= dt;
        if (boostCooldown <= 0 && farDiff < 0.25 && f.boostFuel > 50 && Math.random() < 0.03) boostCooldown = 2.2;
        in.boost = boostCooldown > 1.0 && in.throttle > 0;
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
    volatile List<Flyer> riders = new ArrayList<>();
    final List<Ring> rings = new ArrayList<>();
    final List<Thermal> thermals = new ArrayList<>();
    final List<Spire> spires = new ArrayList<>();
    final ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private double countdown, raceTime, time, finishGrace = -1;
    private BufferedImage staticLayer;
    private Thread thread;
    private final double[][] lowClouds = new double[6][3];
    private final double[][] highClouds = new double[5][3];
    private final double[][] ravens = new double[4][3];

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        setupWorld();
    }

    private static List<Point2D.Double> roundedPolygon(double[][] v, double[] radii) {
        List<Point2D.Double> out = new ArrayList<>();
        int n = v.length;
        for (int i = 0; i < n; i++) {
            double[] p = v[(i - 1 + n) % n], c = v[i], q = v[(i + 1) % n];
            double ux = p[0] - c[0], uy = p[1] - c[1], ul = Math.hypot(ux, uy);
            double wx = q[0] - c[0], wy = q[1] - c[1], wl = Math.hypot(wx, wy);
            ux /= ul; uy /= ul; wx /= wl; wy /= wl;
            double theta = Math.acos(Util.clamp(ux * wx + uy * wy, -1, 1));
            double r = radii[i], d = r / Math.tan(theta / 2), h = r / Math.sin(theta / 2);
            double bx = ux + wx, by = uy + wy, bl = Math.hypot(bx, by);
            bx /= bl; by /= bl;
            double cx = c[0] + bx * h, cy = c[1] + by * h;
            double t1x = c[0] + ux * d, t1y = c[1] + uy * d, t2x = c[0] + wx * d, t2y = c[1] + wy * d;
            double a1 = Math.atan2(t1y - cy, t1x - cx), a2 = Math.atan2(t2y - cy, t2x - cx);
            double sweep = Util.normalizeAngle(a2 - a1);
            int steps = Math.max(8, (int) (Math.abs(sweep) * r / 4));
            for (int k = 0; k <= steps; k++) {
                double a = a1 + sweep * k / steps;
                out.add(new Point2D.Double(cx + Math.cos(a) * r, cy + Math.sin(a) * r));
            }
        }
        return out;
    }

    private void setupWorld() {
        double[][] verts = { { -120, 380 }, { 1185, 70 }, { 1185, 668 } };
        double[] radii = { 85, 215, 215 };
        List<Point2D.Double> raw = roundedPolygon(verts, radii);
        int startI = 0;
        double best = 1e9;
        for (int i = 0; i < raw.size(); i++) {
            double d = raw.get(i).distance(520, 230);
            if (d < best) { best = d; startI = i; }
        }
        List<Point2D.Double> rot = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) rot.add(raw.get((startI + i) % raw.size()));
        track = new Track(rot, 104, 680);
        int n = track.size();
        double[][] ringSpec = { { 0.03, 15 }, { 0.13, -18 }, { 0.31, 10 }, { 0.45, 18 }, { 0.62, -18 }, { 0.74, -15 }, { 0.84, 12 } };
        for (double[] rs : ringSpec) rings.add(new Ring(track, (int) (rs[0] * n), rs[1]));
        double[][] thSpec = { { 0.07, -12, 0 }, { 0.40, 14, 2.5 }, { 0.66, -10, 5 }, { 0.79, 10, 7 } };
        for (double[] ts : thSpec) {
            Point2D.Double p = track.pointAtOffset((int) (ts[0] * n), ts[1]);
            thermals.add(new Thermal(p.x, p.y, 58, 10, ts[2]));
        }
        double[][] spSpec = { { 0.18, 30 }, { 0.43, -28 }, { 0.71, 28 } };
        for (double[] ss : spSpec) {
            Point2D.Double p = track.pointAtOffset((int) (ss[0] * n), ss[1]);
            spires.add(new Spire(p.x, p.y, 13));
        }
        Random r = new Random(21);
        for (double[] c : lowClouds) { c[0] = r.nextDouble() * W; c[1] = r.nextDouble() * H; c[2] = 70 + r.nextDouble() * 60; }
        for (double[] c : highClouds) { c[0] = r.nextDouble() * W; c[1] = r.nextDouble() * H; c[2] = 90 + r.nextDouble() * 70; }
        for (double[] b : ravens) { b[0] = r.nextDouble() * W; b[1] = r.nextDouble() * H; b[2] = r.nextDouble() * 6; }
        buildStaticLayer();
    }

    private void setupRace() {
        particles.clear();
        for (Ring rg : rings) { rg.cooldown = 0; rg.pop = 0; }
        int si = 3;
        double ang = track.angleAt(si);
        Point2D.Double p1 = track.pointAtOffset(si, -24), p2 = track.pointAtOffset(si, 24);
        Flyer a = new Flyer(p1.x, p1.y, ang, new Color(40, 40, 50), new Color(250, 110, 40), new Color(250, 250, 250), new Color(255, 140, 60), "P1", particles);
        Flyer b = new Flyer(p2.x, p2.y, ang, new Color(30, 40, 60), new Color(60, 190, 230), new Color(250, 220, 60), new Color(90, 220, 255), vsAI ? "CPU" : "P2", particles);
        for (Flyer f : new Flyer[] { a, b }) {
            f.vx = Math.cos(ang) * f.speed; f.vy = Math.sin(ang) * f.speed;
            f.lastArcLen = track.progress(f.x, f.y);
            f.unwrappedDistance = f.lastArcLen;
        }
        List<Flyer> list = new ArrayList<>();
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
        for (Ring rg : rings) rg.update(dt);
        for (Thermal th : thermals) th.update(dt);
        for (double[] c : lowClouds) { c[0] += 22 * dt; c[1] += 6 * dt; if (c[0] - c[2] > W) { c[0] = -c[2]; c[1] = Math.random() * H; } }
        for (double[] c : highClouds) { c[0] += 48 * dt; c[1] += 12 * dt; if (c[0] - c[2] > W || c[1] - c[2] > H) { c[0] = -c[2]; c[1] = Math.random() * H * 0.7; } }
        for (double[] b : ravens) { b[0] += 40 * dt; b[1] += Math.sin(time * 0.5 + b[2]) * 15 * dt; if (b[0] > W + 30) { b[0] = -30; b[1] = Math.random() * H; } }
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
        List<Flyer> rs = riders;
        Flyer p1 = rs.get(0), p2 = rs.get(1);
        InputState in1 = new InputState();
        in1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        in1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        in1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState in2;
        if (vsAI) in2 = ai.think(dt, rings, thermals, spires);
        else {
            in2 = new InputState();
            in2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            in2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            in2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        p1.update(dt, in1, track);
        p2.update(dt, in2, track);
        resolveFlyers(p1, p2);
        for (Flyer f : rs) {
            if (!f.alive) continue;
            for (Ring rg : rings) {
                if (rg.active() && Math.hypot(f.x - rg.x, f.y - rg.y) < 24) {
                    rg.cooldown = 4.0;
                    rg.pop = 0.6;
                    f.collectRing();
                }
            }
            for (Thermal th : thermals) {
                if (th.strength() > 0.3 && f.thermalCooldown <= 0 && Math.hypot(f.x - th.x, f.y - th.y) < th.radius * 0.8) f.thermalBurst();
            }
            for (Spire s : spires) {
                double dx = f.x - s.x, dy = f.y - s.y, d = Math.hypot(dx, dy), min = f.radius() + s.radius;
                if (d < min && d > 1e-4) {
                    double nx = dx / d, ny = dy / d;
                    f.x += nx * (min - d + 1); f.y += ny * (min - d + 1);
                    double vn = f.vx * nx + f.vy * ny;
                    if (vn < 0) { f.vx -= 1.6 * vn * nx; f.vy -= 1.6 * vn * ny; }
                    f.angle = Math.atan2(f.vy, f.vx);
                    if (f.spinTimer <= 0) { f.spinOut(0.45); f.damage(14); }
                    f.speed = Math.max(Flyer.MIN_SPEED, f.speed * 0.6);
                }
            }
            if (f.justLapped && !f.finished) {
                Point2D.Double sp = track.centerline.get(0);
                particles.confetti(sp.x, sp.y);
            }
            if (!f.finished && f.lap >= TOTAL_LAPS) { f.finished = true; f.finishTime = raceTime; }
        }
        if (p1.finished && p2.finished) state = State.FINISHED;
        else if ((p1.finished || p2.finished) && finishGrace < 0) finishGrace = 15;
        if (finishGrace > 0) {
            finishGrace -= dt;
            if (finishGrace <= 0) state = State.FINISHED;
        }
    }

    private void resolveFlyers(Flyer a, Flyer b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = a.radius() + b.radius();
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
            a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
            double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
            a.vx -= nx * rel * 0.3; a.vy -= ny * rel * 0.3;
            b.vx += nx * rel * 0.3; b.vy += ny * rel * 0.3;
            if (rel > 120) { a.damage(rel * 0.03); b.damage(rel * 0.03); }
        }
    }

    String debugStatus() {
        StringBuilder sb = new StringBuilder("state=" + state);
        for (Flyer f : riders) sb.append(String.format(" [%s lap=%d dist=%.0f hp=%.0f x=%.0f y=%.0f off=%.1fs]", f.label, f.lap, f.unwrappedDistance, f.health, f.x, f.y, f.offRoadTime));
        return sb.toString();
    }

    private void buildStaticLayer() {
        staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(222, 116, 64), W, H, new Color(176, 70, 44)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(8);
        for (int i = 0; i < 26; i++) {
            double x = r.nextDouble() * W, y = r.nextDouble() * H, w = 80 + r.nextDouble() * 200, h = 50 + r.nextDouble() * 120;
            g.setColor(new Color(110, 40, 30, 50));
            g.fill(new Ellipse2D.Double(x + 8, y + 10, w, h));
            g.setColor(new Color(214 + r.nextInt(30), 110 + r.nextInt(40), 64 + r.nextInt(30)));
            g.fill(new Ellipse2D.Double(x, y, w, h));
            g.setColor(new Color(245, 170, 110, 90));
            g.fill(new Ellipse2D.Double(x + w * 0.15, y + h * 0.1, w * 0.5, h * 0.4));
        }
        for (int i = 0; i < 1200; i++) {
            g.setColor(new Color(120 + r.nextInt(80), 50 + r.nextInt(40), 30, 50));
            double x = r.nextDouble() * W, y = r.nextDouble() * H;
            g.fill(new Rectangle2D.Double(x, y, 1 + r.nextDouble() * 3, 1 + r.nextDouble() * 2));
        }
        for (int i = 0; i < 60; i++) {
            double x = r.nextDouble() * W, y = r.nextDouble() * H, s = 4 + r.nextDouble() * 5;
            g.setColor(new Color(90, 110, 60, 160));
            g.fill(new Ellipse2D.Double(x, y, s, s));
        }
        Path2D.Double center = track.pathAtOffset(0);
        double[] widths = { 58, 44, 30, 16, 6, 0 };
        Color[] cols = { new Color(176, 70, 44), new Color(146, 52, 38), new Color(112, 38, 36), new Color(78, 26, 36), new Color(54, 20, 36), new Color(150, 92, 70) };
        for (int i = 0; i < widths.length; i++) {
            g.setStroke(new BasicStroke((float) (2 * (track.halfWidth + widths[i])), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(cols[i]);
            g.draw(center);
        }
        g.setStroke(new BasicStroke((float) (track.halfWidth * 1.3), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(166, 108, 80));
        g.draw(center);
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[] { 10, 8 }, 0));
        g.setColor(new Color(255, 210, 170, 110));
        g.draw(track.pathAtOffset(track.halfWidth - 2));
        g.draw(track.pathAtOffset(-track.halfWidth + 2));
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(255, 190, 130, 60));
        g.draw(track.pathAtOffset(track.halfWidth + 58));
        g.draw(track.pathAtOffset(-track.halfWidth - 58));
        g.setColor(new Color(255, 150, 100, 40));
        for (int k = 1; k < 4; k++) {
            g.draw(track.pathAtOffset(track.halfWidth + k * 17));
            g.draw(track.pathAtOffset(-track.halfWidth - k * 17));
        }
        Path2D.Double river = new Path2D.Double();
        for (int i = 0; i < track.size(); i++) {
            Point2D.Double p = track.pointAtOffset(i, Math.sin(i * 0.09) * 14);
            if (i == 0) river.moveTo(p.x, p.y); else river.lineTo(p.x, p.y);
        }
        river.closePath();
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(40, 90, 110));
        g.draw(river);
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(90, 160, 170));
        g.draw(river);
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i < 140; i++) {
            int idx = r.nextInt(track.size());
            Point2D.Double p = track.pointAtOffset(idx, (r.nextDouble() * 2 - 1) * track.halfWidth * 0.9);
            g.setColor(new Color(70, 100, 60, 140));
            g.fill(new Ellipse2D.Double(p.x, p.y, 3 + r.nextDouble() * 3, 3));
        }
        Point2D.Double a = track.pointAtOffset(0, -track.halfWidth), b = track.pointAtOffset(0, track.halfWidth);
        for (int k = 0; k < 12; k++) {
            double f = (k + 0.5) / 12;
            g.setColor(k % 2 == 0 ? new Color(255, 255, 255, 200) : new Color(20, 20, 20, 200));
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
        for (double[] c : lowClouds) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(c[0] + 40, c[1] + 50), (float) c[2], new float[] { 0f, 1f },
                    new Color[] { new Color(40, 10, 30, 45), new Color(40, 10, 30, 0) }));
            g.fill(new Ellipse2D.Double(c[0] + 40 - c[2], c[1] + 50 - c[2], c[2] * 2, c[2] * 2));
        }
        for (Spire s : spires) s.draw(g);
        for (Thermal th : thermals) th.draw(g);
        for (Ring rg : rings) rg.draw(g, time);
        particles.draw(g);
        List<Flyer> rs = riders;
        for (Flyer f : rs) f.draw(g);
        for (double[] b : ravens) {
            double flap = Math.sin(time * 7 + b[2]) * 4;
            g.setColor(new Color(30, 20, 25));
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Double p = new Path2D.Double();
            p.moveTo(b[0] - 9, b[1] - 4 + flap * 0.4);
            p.quadTo(b[0] - 4, b[1] - 5 - flap, b[0], b[1]);
            p.quadTo(b[0] + 4, b[1] - 5 - flap, b[0] + 9, b[1] - 4 + flap * 0.4);
            g.draw(p);
            g.setStroke(new BasicStroke(1f));
        }
        for (double[] c : highClouds) drawCloud(g, c[0], c[1], c[2]);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W, 0), 900, new float[] { 0f, 1f },
                new Color[] { new Color(255, 200, 150, 55), new Color(255, 200, 150, 0) }));
        g.fillRect(0, 0, W, H);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, rs); drawCountdown(g); break;
            case RACING: drawHud(g, rs); break;
            case FINISHED: drawHud(g, rs); drawFinish(g, rs); break;
        }
    }

    private void drawCloud(Graphics2D g, double x, double y, double r) {
        for (int i = 0; i < 4; i++) {
            double ox = (i - 1.5) * r * 0.45, oy = Math.sin(i * 1.7) * r * 0.15, rr = r * (0.55 + 0.12 * (i % 2));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(x + ox, y + oy), (float) rr, new float[] { 0f, 1f },
                    new Color[] { new Color(255, 245, 240, 70), new Color(255, 245, 240, 0) }));
            g.fill(new Ellipse2D.Double(x + ox - rr, y + oy - rr, rr * 2, rr * 2));
        }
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
        g.setPaint(new GradientPaint(0, 0, new Color(60, 20, 50, 200), 0, H, new Color(160, 60, 30, 200)));
        g.fillRect(0, 0, W, H);
        double bob = Math.sin(time * 1.6) * 6;
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 70));
        shadowText(g, "WINGSUIT CANYON RUN", (int) (200 + bob), new Color(255, 190, 110));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "EXTREME SPORTS RACING #11  -  Red Rock Proximity Flight", 245, new Color(255, 230, 210));
        g.setFont(new Font("SansSerif", Font.PLAIN, 17));
        shadowText(g, "Fly the gorge. Brushing the canyon rim shreds your suit; spires hurt more.", 300, Color.WHITE);
        shadowText(g, "Golden rings refill your dive meter. Shimmering thermals throw you forward.", 326, new Color(255, 220, 140));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        shadowText(g, "[1]  Two Players          [2]  Vs Computer", 400, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W dive, S flare, A/D bank, SPACE power dive", 450, new Color(255, 170, 120));
        shadowText(g, "P2: Arrow keys, ENTER power dive", 476, new Color(140, 220, 255));
        shadowText(g, "3 laps  -  ESC quits", 530, new Color(230, 230, 230));
    }

    private void drawCountdown(Graphics2D g) {
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        double frac = countdown - Math.floor(countdown);
        g.setFont(new Font("SansSerif", Font.BOLD, (int) (90 + 40 * frac)));
        shadowText(g, txt, H / 2 + 30, new Color(255, 200, 120));
    }

    private void drawHud(Graphics2D g, List<Flyer> rs) {
        if (rs.size() < 2) return;
        drawRiderHud(g, rs.get(0), 14, H - 94);
        drawRiderHud(g, rs.get(1), W - 244, H - 94);
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRoundRect(W / 2 - 150, 8, 300, 30, 14, 14);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        Flyer lead = rs.get(0).unwrappedDistance >= rs.get(1).unwrappedDistance ? rs.get(0) : rs.get(1);
        centerText(g, String.format("TIME %6.1fs   LEAD %s", raceTime, lead.label), 29);
        if (finishGrace > 0) {
            g.setColor(new Color(255, 220, 90));
            centerText(g, String.format("Finish closes in %.0fs", finishGrace), 58);
        }
    }

    private void drawRiderHud(Graphics2D g, Flyer f, int x, int y) {
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(x, y, 230, 86, 12, 12);
        g.setColor(f.wing);
        g.fillRoundRect(x, y, 8, 86, 6, 6);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 14));
        String lapTxt = f.finished ? String.format("DONE %.1fs", f.finishTime) : "LAP " + Math.min(f.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(f.label + "  " + lapTxt, x + 16, y + 18);
        g.drawString(String.format("%3.0f km/h", f.speed * 0.6), x + 142, y + 18);
        g.setFont(new Font("Monospaced", Font.PLAIN, 10));
        g.drawString("SUIT", x + 16, y + 36);
        g.drawString("DIVE", x + 16, y + 54);
        double hp = Util.clamp(f.health / 100, 0, 1);
        g.setColor(new Color(50, 50, 50));
        g.fillRoundRect(x + 64, y + 28, 154, 9, 6, 6);
        g.fillRoundRect(x + 64, y + 46, 154, 9, 6, 6);
        g.setColor(hp > 0.5 ? new Color(110, 220, 110) : hp > 0.25 ? new Color(250, 180, 50) : new Color(240, 70, 60));
        g.fillRoundRect(x + 64, y + 28, (int) (154 * hp), 9, 6, 6);
        g.setColor(new Color(255, 210, 80));
        g.fillRoundRect(x + 64, y + 46, (int) (154 * Util.clamp(f.boostFuel / 100, 0, 1)), 9, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 12));
        if (!f.alive) { g.setColor(new Color(255, 120, 100)); g.drawString("CANOPY! RESPAWNING", x + 16, y + 76); }
        else if (f.burstTimer > 0) { g.setColor(new Color(255, 230, 150)); g.drawString("THERMAL BURST!", x + 16, y + 76); }
        else if (f.offRoadTime > 0 && f.health < 100 && f.spinTimer > 0) { g.setColor(new Color(255, 160, 120)); g.drawString("TUMBLING", x + 16, y + 76); }
        else { g.setColor(new Color(200, 200, 200)); g.drawString("ALT OK", x + 16, y + 76); }
    }

    private void drawFinish(Graphics2D g, List<Flyer> rs) {
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRect(0, 0, W, H);
        Flyer a = rs.get(0), b = rs.get(1);
        Flyer win = (a.finished && b.finished) ? (a.finishTime <= b.finishTime ? a : b) : (a.finished ? a : b);
        g.setFont(new Font("SansSerif", Font.BOLD, 60));
        shadowText(g, "TOUCHDOWN", H / 2 - 80, new Color(255, 190, 110));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, win.label + " WINS!  " + String.format("%.1fs", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        for (int i = 0; i < 2; i++) {
            Flyer f = rs.get(i);
            shadowText(g, f.label + ": " + (f.finished ? String.format("%.1fs", f.finishTime) : "DNF") + String.format("   (rim scrapes %.1fs)", f.offRoadTime), H / 2 + 25 + i * 26, new Color(230, 230, 230));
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
