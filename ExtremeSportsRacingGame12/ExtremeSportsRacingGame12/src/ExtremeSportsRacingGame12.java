import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame12 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Kitesurf Showdown - Extreme Sports Racing #12");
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

class Wind {
    double angle = Math.PI * 0.25, target = Math.PI * 0.25, strength = 1.0;
    double shiftTimer = 8, gustTimer = 6, gustLeft;
    private final Random r = new Random(4242);

    void update(double dt) {
        shiftTimer -= dt;
        if (shiftTimer <= 0) {
            shiftTimer = 9 + r.nextDouble() * 6;
            target = angle + (r.nextBoolean() ? 1 : -1) * (0.6 + r.nextDouble() * 1.0);
        }
        double d = Util.normalizeAngle(target - angle);
        angle += Util.clamp(d, -0.22 * dt, 0.22 * dt);
        gustTimer -= dt;
        if (gustTimer <= 0) { gustTimer = 6 + r.nextDouble() * 5; gustLeft = 2.6; }
        double want = 1.0;
        if (gustLeft > 0) { gustLeft -= dt; want = 1.5; }
        strength += (want - strength) * Util.clamp(2.5 * dt, 0, 1);
    }

    boolean gusting() { return gustLeft > 0; }
    double vx() { return Math.cos(angle); }
    double vy() { return Math.sin(angle); }

    static double pointOfSail(double heading, double windAngle) {
        return Math.abs(Util.normalizeAngle(heading - (windAngle + Math.PI)));
    }

    static double efficiency(double phi) {
        double noGo = 0.6;
        if (phi < noGo) return 0.33;
        if (phi <= Math.PI / 2) return 0.33 + 0.85 * Math.sin((phi - noGo) / (Math.PI / 2 - noGo) * Math.PI / 2);
        return 1.18 - 0.42 * Math.pow((phi - Math.PI / 2) / (Math.PI / 2), 1.3);
    }

    static String sailName(double phi) {
        if (phi < 0.6) return "IN IRONS";
        if (phi < 1.15) return "CLOSE HAULED";
        if (phi < 2.0) return "BEAM REACH";
        if (phi < 2.7) return "BROAD REACH";
        return "RUNNING";
    }
}

class Buoy {
    final double x, y, phase;
    final double radius = 7;

    Buoy(double x, double y, double phase) { this.x = x; this.y = y; this.phase = phase; }

    void draw(Graphics2D g, double t) {
        double bob = Math.sin(t * 2.5 + phase) * 1.2;
        g.setColor(new Color(255, 255, 255, 90));
        double rr = 10 + (t * 6 + phase) % 6;
        g.draw(new Ellipse2D.Double(x - rr, y - rr * 0.8, rr * 2, rr * 1.6));
        g.setColor(new Color(0, 60, 80, 70));
        g.fill(new Ellipse2D.Double(x - radius + 3, y - radius + 4, radius * 2, radius * 2));
        g.setColor(new Color(255, 120, 30));
        g.fill(new Ellipse2D.Double(x - radius, y - radius + bob, radius * 2, radius * 2));
        g.setColor(new Color(255, 255, 255));
        g.fill(new Rectangle2D.Double(x - radius + 1, y - 1.5 + bob, radius * 2 - 2, 3));
        g.setColor(new Color(255, 200, 150));
        g.fill(new Ellipse2D.Double(x - 3, y - 5 + bob, 3, 3));
    }
}

class Kiter {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped;
    double respawnTimer, spinTimer, invuln, finishTime = -1, offRoadTime;
    int lap;
    double lastArcLen, unwrappedDistance;
    double animT, sprayTimer, sail, phi;
    double kiteX, kiteY;
    final Color kite, kite2, wetsuit, board;
    final String label;
    final ParticleSystem particles;

    static final double MAX_SPEED = 340, ACCEL = 260, BRAKE = 320, DRAG = 90, MAX_REVERSE = -60;
    static final double TURN_RATE = 2.6, GRIP = 4.2, BOOST_MULT = 1.35, RADIUS = 14, LINE = 72;

    Kiter(double x, double y, double angle, Color kite, Color kite2, Color wetsuit, Color board, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.kite = kite; this.kite2 = kite2; this.wetsuit = wetsuit; this.board = board;
        this.label = label; this.particles = ps;
        kiteX = x; kiteY = y;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track, Wind wind) {
        justLapped = false;
        animT += dt;
        if (invuln > 0) invuln -= dt;
        phi = Wind.pointOfSail(angle, wind.angle);
        sail = Wind.efficiency(phi);
        double sweep = boosting ? Math.sin(animT * 3.2) * 0.9 : Math.sin(animT * 1.2) * 0.35;
        double ka = wind.angle + sweep;
        double tkx = x + Math.cos(ka) * LINE, tky = y + Math.sin(ka) * LINE;
        kiteX += (tkx - kiteX) * Util.clamp(5 * dt, 0, 1);
        kiteY += (tky - kiteY) * Util.clamp(5 * dt, 0, 1);
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        boolean onCourse = track.distanceFromCenterline(x, y) < track.halfWidth;
        if (!onCourse && !finished) offRoadTime += dt;
        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 5 * dt;
            speed *= Math.pow(0.3, dt);
            boosting = false;
        } else {
            applyControls(dt, finished ? new InputState() : in, onCourse, wind);
        }
        if (finished) speed *= Math.pow(0.3, dt);
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = Math.max(2.0, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 1.6);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        double drift = 14 * wind.strength;
        x = Util.clamp(x + (vx + wind.vx() * drift) * dt, 10, 1270);
        y = Util.clamp(y + (vy + wind.vy() * drift) * dt, 10, 710);

        double s = track.progress(x, y);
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
        else boostFuel = Math.min(100, boostFuel + (wind.gusting() ? 20 : 11) * dt);
        emitSpray(dt, onCourse);
    }

    private void applyControls(double dt, InputState in, boolean onCourse, Wind wind) {
        boosting = in.boost && boostFuel > 5 && in.throttle > 0;
        double power = sail * (0.72 + 0.28 * wind.strength);
        double top = MAX_SPEED * power * (boosting ? BOOST_MULT : 1.0) * (onCourse ? 1.0 : 0.5);
        if (in.throttle > 0.05) speed += ACCEL * Math.max(0.35, power) * (boosting ? 1.5 : 1.0) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.4) * dt;
        else speed -= Math.signum(speed) * Math.min(Math.abs(speed), DRAG * dt);
        if (speed > top) speed = Math.max(top, speed - 300 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / 150, 0.4, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }

    private void emitSpray(double dt, boolean onCourse) {
        sprayTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (sprayTimer > 0 || spd < 40) return;
        sprayTimer = 0.04;
        double rx = x - Math.cos(angle) * 16, ry = y - Math.sin(angle) * 16;
        double side = -Math.sin(angle), sideY = Math.cos(angle);
        particles.add(new Particle(rx, ry, side * 50 - vx * 0.15, sideY * 50 - vy * 0.15, 0.8, 3, 6, new Color(240, 255, 255, 150), Particle.Kind.DUST));
        particles.add(new Particle(rx, ry, -side * 50 - vx * 0.15, -sideY * 50 - vy * 0.15, 0.8, 3, 6, new Color(240, 255, 255, 150), Particle.Kind.DUST));
        if (spd > 220) {
            particles.add(new Particle(x, y, (Math.random() - 0.5) * 80, (Math.random() - 0.5) * 80, 0.35, 2.5, 1, Color.WHITE, Particle.Kind.SPARK));
        }
        if (boosting) particles.add(new Particle(x, y, vx * 0.6, vy * 0.6, 0.2, 3, 0, new Color(255, 255, 255, 170), Particle.Kind.STREAK));
        if (!onCourse) particles.add(new Particle(rx, ry, -vx * 0.1, -vy * 0.1, 0.6, 5, 8, new Color(230, 215, 170, 120), Particle.Kind.DUST));
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    void damage(double amount) {
        if (!alive || invuln > 0) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.2;
            for (int i = 0; i < 26; i++) {
                double a = Math.random() * Math.PI * 2, sp = 40 + Math.random() * 150;
                particles.add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.9, 5, 7,
                        i % 2 == 0 ? kite : new Color(240, 255, 255, 200), Particle.Kind.DUST));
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

    void drawRider(Graphics2D g) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        Composite oc = g.getComposite();
        if (invuln > 0 && ((int) (animT * 12)) % 2 == 0) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        double toKite = Math.atan2(kiteY - y, kiteX - x);
        g.translate(x, y);
        g.rotate(angle);
        g.setColor(new Color(0, 50, 70, 60));
        g.fill(new RoundRectangle2D.Double(-16, -3, 36, 13, 10, 10));
        g.setColor(board);
        g.fill(new RoundRectangle2D.Double(-18, -6, 36, 12, 11, 11));
        g.setColor(board.darker());
        g.draw(new RoundRectangle2D.Double(-18, -6, 36, 12, 11, 11));
        g.setColor(new Color(255, 255, 255, 150));
        g.fill(new Rectangle2D.Double(-3, -5, 6, 10));
        g.setColor(new Color(40, 40, 44));
        g.fill(new RoundRectangle2D.Double(-12, -4, 6, 8, 3, 3));
        g.fill(new RoundRectangle2D.Double(6, -4, 6, 8, 3, 3));
        g.rotate(Util.normalizeAngle(toKite - angle) * 0.35);
        g.setColor(wetsuit);
        g.fill(new Ellipse2D.Double(-11, -6, 22, 12));
        g.setColor(new Color(30, 30, 30));
        g.fill(new Rectangle2D.Double(-5, -6, 10, 12));
        g.setTransform(old);
        g.translate(x, y);
        g.rotate(toKite);
        g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(225, 180, 140));
        g.draw(new Line2D.Double(0, -5, 12, -7));
        g.draw(new Line2D.Double(0, 5, 12, 7));
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(50, 50, 55));
        g.draw(new Line2D.Double(13, -11, 13, 11));
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(200, 140, 90));
        g.fill(new Ellipse2D.Double(-6, -5, 10, 10));
        g.setColor(new Color(60, 40, 30));
        g.fill(new Arc2D.Double(-6, -5, 10, 10, 90, 180, Arc2D.CHORD));
        g.setTransform(old);
        g.setComposite(oc);
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(new Color(0, 0, 0, 120));
        g.drawString(label, (int) x - 5, (int) y + 29);
        g.setColor(Color.WHITE);
        g.drawString(label, (int) x - 6, (int) y + 28);
    }

    void drawKite(Graphics2D g) {
        if (!alive) return;
        double toRider = Math.atan2(y - kiteY, x - kiteX);
        double px = -Math.sin(toRider), py = Math.cos(toRider);
        double span = 30;
        Point2D.Double tipA = new Point2D.Double(kiteX + px * span, kiteY + py * span);
        Point2D.Double tipB = new Point2D.Double(kiteX - px * span, kiteY - py * span);
        double barX = x + Math.cos(toRider + Math.PI) * 13, barY = y + Math.sin(toRider + Math.PI) * 13;
        g.setColor(new Color(30, 30, 30, 140));
        g.draw(new Line2D.Double(barX + px * 10, barY + py * 10, tipA.x, tipA.y));
        g.draw(new Line2D.Double(barX - px * 10, barY - py * 10, tipB.x, tipB.y));
        AffineTransform old = g.getTransform();
        g.translate(kiteX + 22, kiteY + 30);
        g.rotate(toRider + Math.PI / 2);
        g.setColor(new Color(0, 50, 70, 45));
        g.fill(kiteShape());
        g.setTransform(old);
        g.translate(kiteX, kiteY);
        g.rotate(toRider + Math.PI / 2);
        Path2D.Double k = kiteShape();
        g.setPaint(new GradientPaint(0, -14, kite, 0, 10, kite2));
        g.fill(k);
        g.setColor(new Color(255, 255, 255, 140));
        g.setStroke(new BasicStroke(1.2f));
        for (int i = -2; i <= 2; i++) g.draw(new Line2D.Double(i * 10, -10 + Math.abs(i) * 3.5, i * 9, 2 + Math.abs(i) * 2));
        g.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(kite.darker());
        Path2D.Double le = new Path2D.Double();
        le.moveTo(-31, 6);
        le.quadTo(0, -26, 31, 6);
        g.draw(le);
        g.setStroke(new BasicStroke(1f));
        g.setTransform(old);
    }

    private Path2D.Double kiteShape() {
        Path2D.Double k = new Path2D.Double();
        k.moveTo(-31, 6);
        k.quadTo(0, -26, 31, 6);
        k.quadTo(0, -6, -31, 6);
        k.closePath();
        return k;
    }
}

class AIDriver {
    private final Kiter k;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer, lastProgress;
    private int tackSide = 1;

    AIDriver(Kiter k, Track track) { this.k = k; this.track = track; }

    InputState think(double dt, Wind wind, List<Buoy> buoys) {
        InputState in = new InputState();
        int idx = track.nearestIndex(k.x, k.y);
        Point2D.Double target = track.centerline.get((idx + 13) % track.size());
        double desired = Math.atan2(target.y - k.y, target.x - k.x);
        double upwind = wind.angle + Math.PI;
        if (Wind.pointOfSail(desired, wind.angle) < 0.75) {
            Point2D.Double c = track.centerline.get(idx), n = track.normals.get(idx);
            double lateral = (k.x - c.x) * n.x + (k.y - c.y) * n.y;
            double head = upwind + 0.85 * tackSide;
            double latVel = Math.cos(head) * n.x + Math.sin(head) * n.y;
            if (lateral * Math.signum(latVel) > track.halfWidth * 0.55) tackSide = -tackSide;
            desired = upwind + 0.85 * tackSide;
        }
        double diff = Util.normalizeAngle(desired - k.angle);
        for (Buoy b : buoys) {
            double dx = b.x - k.x, dy = b.y - k.y, d = Math.hypot(dx, dy);
            if (d < 50) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - k.angle);
                if (Math.abs(a) < 0.6) diff += a < 0 ? 0.4 : -0.4;
            }
        }
        in.steer = Util.clamp(diff * 1.7, -1, 1);
        Point2D.Double far = track.centerline.get((idx + 40) % track.size());
        double farDiff = Math.abs(Util.normalizeAngle(Math.atan2(far.y - k.y, far.x - k.x) - k.angle));
        double wanted = Kiter.MAX_SPEED * 1.2 * (1 - 0.62 * Util.clamp(farDiff / 0.7, 0, 1));
        in.throttle = Math.abs(diff) > 1.3 ? 0.3 : (k.speed > wanted + 30 ? -0.5 : 1.0);
        boostCooldown -= dt;
        if (boostCooldown <= 0 && k.boostFuel > 45 && Math.random() < 0.02) boostCooldown = 2.2;
        in.boost = boostCooldown > 1.0 && in.throttle > 0.9;
        stuckTimer += dt;
        if (k.unwrappedDistance > lastProgress + 40 || !k.alive) { lastProgress = k.unwrappedDistance; stuckTimer = 0; }
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            in.throttle = -1;
            in.steer = -in.steer;
            in.boost = false;
        } else if (stuckTimer > 3.0) {
            reverseTimer = 0.9;
            stuckTimer = 0;
            tackSide = -tackSide;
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
    volatile List<Kiter> riders = new ArrayList<>();
    final List<Buoy> buoys = new ArrayList<>();
    final Wind wind = new Wind();
    final ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private double countdown, raceTime, time, finishGrace = -1;
    private BufferedImage staticLayer;
    private Thread thread;
    private final double[][] waves = new double[90][2];
    private final double[][] gustPatches = new double[8][3];
    private final double[][] gulls = new double[4][3];
    private final double[][] palms = { { 560, 380, 0 }, { 610, 350, 1.3 }, { 700, 372, 2.1 }, { 655, 410, 3.0 }, { 740, 395, 4.4 } };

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
        double[][] verts = { { 150, 140 }, { 1130, 140 }, { 1130, 505 }, { 640, 650 }, { 150, 505 } };
        double[] radii = { 160, 160, 150, 560, 150 };
        List<Point2D.Double> raw = roundedPolygon(verts, radii);
        int startI = 0;
        double best = 1e9;
        for (int i = 0; i < raw.size(); i++) {
            double d = raw.get(i).distance(500, 150);
            if (d < best) { best = d; startI = i; }
        }
        List<Point2D.Double> rot = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) rot.add(raw.get((startI + i) % raw.size()));
        track = new Track(rot, 100, 680);
        for (int i = 20; i < track.size(); i += 34) {
            for (int side = -1; side <= 1; side += 2) {
                Point2D.Double p = track.pointAtOffset(i + (side > 0 ? 17 : 0), side * (track.halfWidth + 4));
                buoys.add(new Buoy(p.x, p.y, i * 0.37 + side));
            }
        }
        Random r = new Random(31);
        for (double[] w : waves) { w[0] = r.nextDouble() * W; w[1] = r.nextDouble() * H; }
        for (double[] gp : gustPatches) { gp[0] = -999; gp[1] = -999; gp[2] = 50 + r.nextDouble() * 60; }
        for (double[] gl : gulls) { gl[0] = r.nextDouble() * W; gl[1] = r.nextDouble() * H; gl[2] = r.nextDouble() * 6; }
        buildStaticLayer();
    }

    private void setupRace() {
        particles.clear();
        int si = 3;
        double ang = track.angleAt(si);
        Point2D.Double p1 = track.pointAtOffset(si, -24), p2 = track.pointAtOffset(si, 24);
        Kiter a = new Kiter(p1.x, p1.y, ang, new Color(250, 70, 90), new Color(255, 190, 60), new Color(40, 40, 50), new Color(250, 250, 250), "P1", particles);
        Kiter b = new Kiter(p2.x, p2.y, ang, new Color(120, 80, 230), new Color(60, 220, 200), new Color(30, 50, 70), new Color(255, 220, 60), vsAI ? "CPU" : "P2", particles);
        for (Kiter k : new Kiter[] { a, b }) {
            k.lastArcLen = track.progress(k.x, k.y);
            k.unwrappedDistance = k.lastArcLen;
        }
        List<Kiter> list = new ArrayList<>();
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
        boolean wasGusting = wind.gusting();
        wind.update(dt);
        double wx = wind.vx(), wy = wind.vy();
        for (double[] w : waves) {
            w[0] += wx * 30 * wind.strength * dt;
            w[1] += wy * 30 * wind.strength * dt;
            if (w[0] < -20) w[0] += W + 40;
            if (w[0] > W + 20) w[0] -= W + 40;
            if (w[1] < -20) w[1] += H + 40;
            if (w[1] > H + 20) w[1] -= H + 40;
        }
        if (!wasGusting && wind.gusting()) {
            for (double[] gp : gustPatches) {
                double off = (Math.random() - 0.5) * 1400;
                gp[0] = W / 2.0 - wx * 800 - wy * off;
                gp[1] = H / 2.0 - wy * 800 + wx * off;
            }
        }
        for (double[] gp : gustPatches) { gp[0] += wx * 260 * dt; gp[1] += wy * 260 * dt; }
        for (double[] gl : gulls) {
            gl[0] += (wx * 30 + 40) * dt; gl[1] += (wy * 30 + Math.sin(time * 0.6 + gl[2]) * 15) * dt;
            if (gl[0] > W + 40) gl[0] = -40;
            if (gl[1] > H + 40) gl[1] = -40;
            if (gl[1] < -40) gl[1] = H + 40;
        }
        if (state == State.COUNTDOWN) {
            countdown -= dt;
            if (countdown <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        } else {
            for (Kiter k : riders) {
                double ka = wind.angle + Math.sin(time * 1.2) * 0.35;
                k.kiteX += (k.x + Math.cos(ka) * Kiter.LINE - k.kiteX) * Util.clamp(5 * dt, 0, 1);
                k.kiteY += (k.y + Math.sin(ka) * Kiter.LINE - k.kiteY) * Util.clamp(5 * dt, 0, 1);
            }
        }
        particles.update(dt);
    }

    private void updateRace(double dt) {
        raceTime += dt;
        List<Kiter> rs = riders;
        Kiter p1 = rs.get(0), p2 = rs.get(1);
        InputState in1 = new InputState();
        in1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        in1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        in1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState in2;
        if (vsAI) in2 = ai.think(dt, wind, buoys);
        else {
            in2 = new InputState();
            in2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            in2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            in2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        p1.update(dt, in1, track, wind);
        p2.update(dt, in2, track, wind);
        resolveKiters(p1, p2);
        for (Kiter k : rs) {
            if (!k.alive) continue;
            for (Buoy b : buoys) {
                double dx = k.x - b.x, dy = k.y - b.y, d = Math.hypot(dx, dy), min = k.radius() + b.radius;
                if (d < min && d > 1e-4) {
                    double nx = dx / d, ny = dy / d;
                    k.x += nx * (min - d + 0.5); k.y += ny * (min - d + 0.5);
                    if (k.x < 12 || k.x > W - 12 || k.y < 12 || k.y > H - 12) {
                        int ci = track.nearestIndex(k.x, k.y);
                        Point2D.Double c = track.centerline.get(ci);
                        double cx = c.x - k.x, cy = c.y - k.y, cl = Math.max(1e-3, Math.hypot(cx, cy));
                        k.x += cx / cl * (min + 2); k.y += cy / cl * (min + 2);
                    }
                    double vn = k.vx * nx + k.vy * ny;
                    if (vn < 0) { k.vx -= 1.4 * vn * nx; k.vy -= 1.4 * vn * ny; }
                    k.speed *= 0.7;
                    if (Math.abs(vn) > 150) k.damage(4);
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

    private void resolveKiters(Kiter a, Kiter b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = a.radius() + b.radius();
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
            a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
            double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
            a.vx -= nx * rel * 0.3; a.vy -= ny * rel * 0.3;
            b.vx += nx * rel * 0.3; b.vy += ny * rel * 0.3;
            if (rel > 140) { a.damage(rel * 0.04); b.damage(rel * 0.04); a.spinOut(0.4); b.spinOut(0.4); }
        }
        double kd = Math.hypot(a.kiteX - b.kiteX, a.kiteY - b.kiteY);
        if (kd < 24 && a.invuln <= 0 && b.invuln <= 0) {
            a.spinOut(0.7); b.spinOut(0.7);
            a.damage(8); b.damage(8);
            a.invuln = 1.2; b.invuln = 1.2;
        }
    }

    String debugStatus() {
        StringBuilder sb = new StringBuilder("state=" + state + String.format(" wind=%.2f str=%.2f", wind.angle, wind.strength));
        for (Kiter k : riders) sb.append(String.format(" [%s lap=%d dist=%.0f hp=%.0f x=%.0f y=%.0f off=%.1fs]", k.label, k.lap, k.unwrappedDistance, k.health, k.x, k.y, k.offRoadTime));
        return sb.toString();
    }

    private void buildStaticLayer() {
        staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(40, 200, 205), W, H, new Color(20, 130, 180)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(12);
        double[][] bars = { { 640, 380, 300, 120 }, { 60, 660, 260, 90 }, { 1230, 690, 240, 80 }, { 1240, 40, 200, 70 }, { 30, 30, 180, 60 }, { 420, 250, 90, 30 }, { 880, 480, 110, 34 } };
        for (double[] b : bars) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(b[0], b[1]), (float) (b[2] * 0.75), new float[] { 0f, 1f },
                    new Color[] { new Color(150, 235, 220, 200), new Color(150, 235, 220, 0) }));
            g.fill(new Ellipse2D.Double(b[0] - b[2] * 0.75, b[1] - b[2] * 0.75, b[2] * 1.5, b[2] * 1.5));
            g.setColor(new Color(236, 222, 176));
            g.fill(new Ellipse2D.Double(b[0] - b[2] / 2, b[1] - b[3] / 2, b[2], b[3]));
            g.setColor(new Color(250, 240, 210));
            g.fill(new Ellipse2D.Double(b[0] - b[2] * 0.4, b[1] - b[3] * 0.4, b[2] * 0.6, b[3] * 0.5));
            for (int i = 0; i < 12; i++) {
                g.setColor(new Color(210, 196, 150, 120));
                double ox = (r.nextDouble() - 0.5) * b[2] * 0.8, oy = (r.nextDouble() - 0.5) * b[3] * 0.6;
                g.draw(new Arc2D.Double(b[0] + ox - 6, b[1] + oy - 2, 12, 4, 0, 180, Arc2D.OPEN));
            }
        }
        g.setStroke(new BasicStroke((float) (track.trackWidth + 10), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(20, 120, 170, 120));
        g.draw(track.pathAtOffset(0));
        g.setStroke(new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(22, 110, 165, 110));
        g.draw(track.pathAtOffset(0));
        g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 1, new float[] { 3, 12 }, 0));
        g.setColor(new Color(255, 255, 255, 120));
        g.draw(track.pathAtOffset(track.halfWidth));
        g.draw(track.pathAtOffset(-track.halfWidth));
        g.setStroke(new BasicStroke(1f));
        Point2D.Double a = track.pointAtOffset(0, -track.halfWidth - 14), b = track.pointAtOffset(0, track.halfWidth + 14);
        g.setColor(new Color(255, 255, 255, 200));
        g.setStroke(new BasicStroke(2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 1, new float[] { 8, 6 }, 0));
        g.draw(new Line2D.Double(a, b));
        g.setStroke(new BasicStroke(1f));
        for (Point2D.Double p : new Point2D.Double[] { a, b }) {
            g.setColor(new Color(240, 240, 240));
            g.fill(new Ellipse2D.Double(p.x - 9, p.y - 9, 18, 18));
            g.setColor(new Color(220, 40, 60));
            g.fill(new Rectangle2D.Double(p.x - 1, p.y - 22, 2, 16));
            Path2D.Double flag = new Path2D.Double();
            flag.moveTo(p.x + 1, p.y - 22); flag.lineTo(p.x + 14, p.y - 18); flag.lineTo(p.x + 1, p.y - 14); flag.closePath();
            g.fill(flag);
        }
        g.dispose();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(staticLayer, 0, 0, null);
        drawOcean(g);
        drawIsland(g);
        for (Buoy b : buoys) b.draw(g, time);
        particles.draw(g);
        List<Kiter> rs = riders;
        for (Kiter k : rs) k.drawRider(g);
        for (Kiter k : rs) k.drawKite(g);
        for (double[] gl : gulls) {
            double flap = Math.sin(time * 8 + gl[2]) * 4;
            drawGull(g, gl[0] + 30, gl[1] + 40, flap, new Color(0, 60, 80, 50));
            drawGull(g, gl[0], gl[1], flap, Color.WHITE);
        }
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W * 0.8, -100), 800, new float[] { 0f, 1f },
                new Color[] { new Color(255, 255, 220, 60), new Color(255, 255, 220, 0) }));
        g.fillRect(0, 0, W, H);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, rs); drawCountdown(g); break;
            case RACING: drawHud(g, rs); break;
            case FINISHED: drawHud(g, rs); drawFinish(g, rs); break;
        }
    }

    private void drawOcean(Graphics2D g) {
        for (double[] gp : gustPatches) {
            if (gp[0] < -300) continue;
            g.setPaint(new RadialGradientPaint(new Point2D.Double(gp[0], gp[1]), (float) (gp[2] * 2), new float[] { 0f, 1f },
                    new Color[] { new Color(10, 60, 110, 70), new Color(10, 60, 110, 0) }));
            g.fill(new Ellipse2D.Double(gp[0] - gp[2] * 2, gp[1] - gp[2] * 2, gp[2] * 4, gp[2] * 4));
        }
        double wa = wind.angle;
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int i = 0; i < waves.length; i++) {
            double[] w = waves[i];
            double life = (Math.sin(time * 1.3 + i * 0.77) + 1) / 2;
            g.setColor(new Color(255, 255, 255, (int) (40 + 90 * life * Math.min(1, wind.strength))));
            AffineTransform at = g.getTransform();
            g.translate(w[0], w[1]);
            g.rotate(wa + Math.PI / 2);
            g.draw(new Arc2D.Double(-10, -3, 20, 8, 20, 140, Arc2D.OPEN));
            g.setTransform(at);
        }
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i < 40; i++) {
            double x = (i * 131 + time * 7) % W, y = (i * 211) % H;
            double tw = Math.max(0, Math.sin(time * 3 + i * 1.9));
            g.setColor(new Color(255, 255, 240, (int) (180 * tw)));
            g.fill(new Ellipse2D.Double(x - 1.5, y - 1.5, 3, 3));
        }
    }

    private void drawIsland(Graphics2D g) {
        for (double[] p : palms) {
            double sway = Math.sin(time * 1.4 + p[2]) * 0.12 + wind.strength * 0.08;
            AffineTransform at = g.getTransform();
            g.translate(p[0], p[1]);
            g.setColor(new Color(0, 60, 40, 50));
            g.fill(new Ellipse2D.Double(4, 6, 46, 22));
            g.setColor(new Color(120, 90, 60));
            g.fill(new Ellipse2D.Double(-4, -4, 8, 8));
            g.rotate(wind.angle * 0.15 + sway);
            for (int f = 0; f < 7; f++) {
                double a = f * Math.PI * 2 / 7 + p[2];
                Path2D.Double frond = new Path2D.Double();
                double fx = Math.cos(a) * 26, fy = Math.sin(a) * 26;
                frond.moveTo(0, 0);
                frond.quadTo(Math.cos(a + 0.35) * 16, Math.sin(a + 0.35) * 16, fx, fy);
                frond.quadTo(Math.cos(a - 0.35) * 16, Math.sin(a - 0.35) * 16, 0, 0);
                g.setColor(f % 2 == 0 ? new Color(40, 140, 70) : new Color(70, 170, 80));
                g.fill(frond);
            }
            g.setColor(new Color(110, 80, 40));
            g.fill(new Ellipse2D.Double(-3, -3, 6, 6));
            g.setTransform(at);
        }
    }

    private void drawGull(Graphics2D g, double x, double y, double flap, Color c) {
        g.setColor(c);
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x - 11, y - 6 + flap * 0.4);
        p.quadTo(x - 5, y - 6 - flap, x, y);
        p.quadTo(x + 5, y - 6 - flap, x + 11, y - 6 + flap * 0.4);
        g.draw(p);
        g.setStroke(new BasicStroke(1f));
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
        g.setPaint(new GradientPaint(0, 0, new Color(0, 60, 90, 190), 0, H, new Color(0, 120, 130, 190)));
        g.fillRect(0, 0, W, H);
        double bob = Math.sin(time * 1.7) * 6;
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 72));
        shadowText(g, "KITESURF SHOWDOWN", (int) (200 + bob), new Color(255, 230, 120));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "EXTREME SPORTS RACING #12  -  Turquoise Lagoon Tri-Oval", 245, new Color(220, 255, 250));
        g.setFont(new Font("SansSerif", Font.PLAIN, 17));
        shadowText(g, "Speed comes from the wind: beam reach is fastest, straight upwind you stall (zig-zag to tack).", 300, Color.WHITE);
        shadowText(g, "The wind shifts every few seconds and gusts darken the water. Watch the wind arrow.", 326, new Color(255, 230, 150));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        shadowText(g, "[1]  Two Players          [2]  Vs Computer", 400, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W power, S edge/brake, A/D carve, SPACE kite loop", 450, new Color(255, 160, 170));
        shadowText(g, "P2: Arrow keys, ENTER kite loop", 476, new Color(190, 170, 255));
        shadowText(g, "3 laps  -  ESC quits", 530, new Color(230, 230, 230));
    }

    private void drawCountdown(Graphics2D g) {
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        double frac = countdown - Math.floor(countdown);
        g.setFont(new Font("SansSerif", Font.BOLD, (int) (90 + 40 * frac)));
        shadowText(g, txt, H / 2 + 30, new Color(255, 235, 130));
    }

    private void drawWindGauge(Graphics2D g) {
        int cx = W / 2, cy = 62;
        g.setColor(new Color(0, 0, 0, 130));
        g.fillRoundRect(cx - 120, 41, 240, 46, 16, 16);
        g.setColor(new Color(255, 255, 255, 60));
        g.fill(new Ellipse2D.Double(cx - 96, cy - 20, 40, 40));
        AffineTransform at = g.getTransform();
        g.translate(cx - 76, cy);
        g.rotate(wind.angle);
        g.setColor(wind.gusting() ? new Color(255, 220, 90) : Color.WHITE);
        Path2D.Double arrow = new Path2D.Double();
        arrow.moveTo(18, 0); arrow.lineTo(4, -9); arrow.lineTo(4, -3); arrow.lineTo(-18, -3);
        arrow.lineTo(-18, 3); arrow.lineTo(4, 3); arrow.lineTo(4, 9); arrow.closePath();
        g.fill(arrow);
        g.setTransform(at);
        g.setFont(new Font("Monospaced", Font.BOLD, 14));
        g.setColor(Color.WHITE);
        g.drawString(String.format("WIND %2.0f kn", 14 + 8 * wind.strength), cx - 44, cy - 4);
        for (int i = 0; i < 6; i++) {
            boolean on = wind.strength > 0.9 + i * 0.1;
            g.setColor(on ? (i >= 3 ? new Color(255, 200, 70) : new Color(120, 230, 230)) : new Color(80, 80, 80));
            g.fillRect(cx - 44 + i * 14, cy + 4, 10, 8 + i * 2);
        }
        if (wind.gusting() && ((int) (time * 4)) % 2 == 0) {
            g.setColor(new Color(255, 220, 90));
            g.drawString("GUST!", cx + 52, cy + 16);
        }
    }

    private void drawHud(Graphics2D g, List<Kiter> rs) {
        if (rs.size() < 2) return;
        drawRiderHud(g, rs.get(0), 14, H - 94);
        drawRiderHud(g, rs.get(1), W - 244, H - 94);
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRoundRect(W / 2 - 150, 8, 300, 30, 14, 14);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        Kiter lead = rs.get(0).unwrappedDistance >= rs.get(1).unwrappedDistance ? rs.get(0) : rs.get(1);
        centerText(g, String.format("TIME %6.1fs   LEAD %s", raceTime, lead.label), 29);
        drawWindGauge(g);
        if (finishGrace > 0) {
            g.setColor(new Color(255, 220, 90));
            g.setFont(new Font("Monospaced", Font.BOLD, 16));
            centerText(g, String.format("Finish closes in %.0fs", finishGrace), 122);
        }
    }

    private void drawRiderHud(Graphics2D g, Kiter k, int x, int y) {
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(x, y, 230, 86, 12, 12);
        g.setColor(k.kite);
        g.fillRoundRect(x, y, 8, 86, 6, 6);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 14));
        String lapTxt = k.finished ? String.format("DONE %.1fs", k.finishTime) : "LAP " + Math.min(k.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(k.label + "  " + lapTxt, x + 16, y + 18);
        g.drawString(String.format("%2.0f kn", Math.abs(k.speed) * 0.1), x + 170, y + 18);
        g.setFont(new Font("Monospaced", Font.PLAIN, 10));
        g.drawString("BOARD", x + 16, y + 36);
        g.drawString("LOOP", x + 16, y + 54);
        double hp = Util.clamp(k.health / 100, 0, 1);
        g.setColor(new Color(50, 50, 50));
        g.fillRoundRect(x + 64, y + 28, 154, 9, 6, 6);
        g.fillRoundRect(x + 64, y + 46, 154, 9, 6, 6);
        g.setColor(hp > 0.5 ? new Color(110, 220, 110) : hp > 0.25 ? new Color(250, 180, 50) : new Color(240, 70, 60));
        g.fillRoundRect(x + 64, y + 28, (int) (154 * hp), 9, 6, 6);
        g.setColor(new Color(255, 120, 160));
        g.fillRoundRect(x + 64, y + 46, (int) (154 * Util.clamp(k.boostFuel / 100, 0, 1)), 9, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 12));
        double eff = Util.clamp(k.sail / 1.18, 0, 1);
        g.setColor(Util.mix(new Color(255, 100, 90), new Color(120, 255, 160), eff));
        g.drawString(k.alive ? Wind.sailName(k.phi) + String.format("  %3.0f%%", eff * 100) : "KITE DOWN!", x + 16, y + 76);
    }

    private void drawFinish(Graphics2D g, List<Kiter> rs) {
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRect(0, 0, W, H);
        Kiter a = rs.get(0), b = rs.get(1);
        Kiter win = (a.finished && b.finished) ? (a.finishTime <= b.finishTime ? a : b) : (a.finished ? a : b);
        g.setFont(new Font("SansSerif", Font.BOLD, 60));
        shadowText(g, "RACE OVER", H / 2 - 80, new Color(255, 230, 120));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, win.label + " WINS!  " + String.format("%.1fs", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        for (int i = 0; i < 2; i++) {
            Kiter k = rs.get(i);
            shadowText(g, k.label + ": " + (k.finished ? String.format("%.1fs", k.finishTime) : "DNF") + String.format("   (off course %.1fs)", k.offRoadTime), H / 2 + 25 + i * 26, new Color(230, 230, 230));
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
