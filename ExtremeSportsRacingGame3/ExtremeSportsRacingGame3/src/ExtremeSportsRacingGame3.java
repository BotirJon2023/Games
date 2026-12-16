import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame3 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Jet Ski Lagoon — Extreme Sports Racing");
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
    enum Kind { SPLASH, FOAM, SAND, FLAME, CONFETTI }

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
        double d = Math.pow(kind == Kind.FOAM ? 0.9 : 0.96, dt * 60);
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

    synchronized void add(Particle p) { if (particles.size() < 2000) particles.add(p); }

    synchronized void update(double dt) { particles.removeIf(p -> !p.update(dt)); }

    synchronized void draw(Graphics2D g) {
        for (Particle p : particles) {
            g.setColor(Util.alpha(p.color, p.color.getAlpha() * p.alpha()));
            double s = p.size;
            if (p.kind == Particle.Kind.CONFETTI) {
                AffineTransform old = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(p.rot);
                g.fill(new Rectangle2D.Double(-s / 2, -s / 3, s, s * 0.66));
                g.setTransform(old);
            } else if (p.kind == Particle.Kind.FOAM) {
                g.draw(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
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

class Swell {
    final double dx, dy, speed, width, strength;
    double pos;
    final double startPos, endPos;

    Swell(double angle, double speed, double width, double strength, double startPos, double endPos) {
        this.dx = Math.cos(angle); this.dy = Math.sin(angle);
        this.speed = speed; this.width = width; this.strength = strength;
        this.startPos = startPos; this.endPos = endPos; this.pos = startPos;
    }

    boolean update(double dt) { pos += speed * dt; return pos < endPos; }

    double influence(double x, double y) {
        double d = x * dx + y * dy - pos;
        if (Math.abs(d) > width / 2) return 0;
        return Math.cos(d / (width / 2) * Math.PI / 2);
    }

    void draw(Graphics2D g, double t) {
        double px = -dy, py = dx;
        double cx = dx * pos, cy = dy * pos;
        double L = 1700;
        AffineTransform old = g.getTransform();
        g.translate(cx, cy);
        g.rotate(Math.atan2(dy, dx));
        g.setPaint(new GradientPaint((float) (-width / 2), 0, new Color(20, 90, 140, 0), 0, 0, new Color(20, 90, 140, 70)));
        g.fill(new Rectangle2D.Double(-width / 2, -L, width / 2, 2 * L));
        g.setPaint(new GradientPaint(0, 0, new Color(210, 250, 255, 120), (float) (width / 2), 0, new Color(210, 250, 255, 0)));
        g.fill(new Rectangle2D.Double(0, -L, width / 2, 2 * L));
        g.setTransform(old);
        g.setColor(new Color(255, 255, 255, 190));
        g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D.Double crest = new Path2D.Double();
        for (int k = -60; k <= 60; k++) {
            double s = k * 14, wob = Math.sin(s * 0.05 + t * 3) * 4;
            double x = cx + px * s + dx * wob, y = cy + py * s + dy * wob;
            if (k == -60) crest.moveTo(x, y); else crest.lineTo(x, y);
        }
        g.draw(crest);
        g.setStroke(new BasicStroke(1));
        for (int k = -30; k <= 30; k++) {
            double s = k * 28 + (t * 20) % 28;
            double x = cx + px * s - dx * 6, y = cy + py * s - dy * 6;
            g.setColor(new Color(255, 255, 255, 140));
            g.fill(new Ellipse2D.Double(x - 2, y - 2, 4, 4));
        }
    }
}

class Islet {
    final double x, y, r;
    final boolean palm;
    final double phase;

    Islet(double x, double y, double r, boolean palm, double phase) { this.x = x; this.y = y; this.r = r; this.palm = palm; this.phase = phase; }

    void draw(Graphics2D g, double t) {
        double foam = 1 + 0.08 * Math.sin(t * 2 + phase);
        g.setColor(new Color(255, 255, 255, 120));
        g.fill(new Ellipse2D.Double(x - r * 1.35 * foam, y - r * 1.2 * foam, r * 2.7 * foam, r * 2.4 * foam));
        g.setColor(new Color(240, 220, 160));
        g.fill(new Ellipse2D.Double(x - r * 1.15, y - r, r * 2.3, r * 2));
        g.setColor(new Color(120, 110, 100));
        g.fill(new Ellipse2D.Double(x - r * 0.6, y - r * 0.5, r * 1.1, r * 0.9));
        if (palm) GamePanel.drawPalm(g, x + r * 0.2, y - r * 0.1, r * 1.6, t + phase);
    }
}

class JetSki {
    double rescueTimer;
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped, beached;
    double respawnTimer, lastArcLen, unwrappedDistance, finishTime = -1, spinTimer, ghostTimer, bumpCooldown, swellPush, bob;
    int lap, idx;
    final double[] wakeX = new double[40], wakeY = new double[40], wakeA = new double[40], wakeT = new double[40], wakeS = new double[40];
    int wakeHead, wakeCount;
    private double wakeTimer, sprayTimer, clock;

    final Color hull, accent, vest;
    final String label;
    private final ParticleSystem particles;

    static final double MAX_SPEED = 380, MAX_REVERSE = -90, ACCEL = 260, BRAKE = 420, FRICTION = 90;
    static final double TURN_RATE = 2.9, GRIP = 3.6, BOOST_MULT = 1.45, RADIUS = 15;

    JetSki(double x, double y, double angle, Color hull, Color accent, Color vest, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.hull = hull; this.accent = accent; this.vest = vest;
        this.label = label; this.particles = ps;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track, List<Swell> swells) {
        justLapped = false;
        clock += dt;
        if (ghostTimer > 0) ghostTimer -= dt;
        if (bumpCooldown > 0) bumpCooldown -= dt;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        idx = track.nearestIndex(x, y);
        double off = track.lateralOffset(idx, x, y);
        boolean inLane = Math.abs(off) < track.halfWidth;
        beached = off * track.innerSign > track.halfWidth + 34;

        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 6 * dt;
            speed *= Math.pow(0.95, dt * 60);
        } else {
            boosting = in.boost && boostFuel > 5 && in.throttle > 0 && !beached;
            double top = MAX_SPEED * (boosting ? BOOST_MULT : 1) * (inLane ? 1 : 0.72) * (beached ? 0.25 : 1);
            if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1) * (beached ? 0.4 : 1) * dt;
            else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt;
            else if (speed > 0) speed = Math.max(0, speed - FRICTION * dt);
            else speed = Math.min(0, speed + FRICTION * dt);
            if (speed > top) speed = Math.max(top, speed - (beached ? 1200 : BRAKE * 0.6) * dt);
            speed = Math.max(MAX_REVERSE, speed);
            double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.4, 1.0);
            angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
        }
        double grip = Math.max(2.0, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 1.2) * (beached ? 3 : 1);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (Math.cos(angle) * speed - vx) * blend;
        vy += (Math.sin(angle) * speed - vy) * blend;

        swellPush = 0;
        for (Swell s : swells) {
            double f = s.influence(x, y);
            if (f > 0) {
                vx += s.dx * s.strength * f * dt;
                vy += s.dy * s.strength * f * dt;
                swellPush = Math.max(swellPush, f);
            }
        }
        bob = Math.sin(clock * 5) * 0.5 + swellPush * 2.5;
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
        emit(dt);
    }

    private void emit(double dt) {
        double spd = Math.hypot(vx, vy);
        wakeTimer -= dt;
        if (wakeTimer <= 0 && spd > 25 && !beached) {
            wakeTimer = 0.05;
            wakeX[wakeHead] = x - Math.cos(angle) * 16; wakeY[wakeHead] = y - Math.sin(angle) * 16;
            wakeA[wakeHead] = angle; wakeT[wakeHead] = clock; wakeS[wakeHead] = spd;
            wakeHead = (wakeHead + 1) % wakeX.length;
            wakeCount = Math.min(wakeCount + 1, wakeX.length);
        }
        sprayTimer -= dt;
        if (sprayTimer > 0 || spd < 40) return;
        sprayTimer = 0.03;
        double rx = x - Math.cos(angle) * 18, ry = y - Math.sin(angle) * 18;
        if (beached) {
            particles.add(new Particle(rx, ry, -vx * 0.3 + (Math.random() - 0.5) * 60, -vy * 0.3 + (Math.random() - 0.5) * 60,
                    0.5, 4 + Math.random() * 3, 6, new Color(230, 205, 150, 200), Particle.Kind.SAND));
            return;
        }

        particles.add(new Particle(rx, ry, -vx * 0.45 + (Math.random() - 0.5) * 50, -vy * 0.45 + (Math.random() - 0.5) * 50,
                0.4 + Math.random() * 0.3, 4 + Math.random() * 4, 12, new Color(235, 250, 255, 200), Particle.Kind.SPLASH));
        double slip = Math.abs(Util.normalizeAngle(Math.atan2(vy, vx) - angle));
        if (slip > 0.3 || swellPush > 0.4) {
            double side = Math.random() < 0.5 ? -1 : 1;
            particles.add(new Particle(x, y, -Math.sin(angle) * side * 120, Math.cos(angle) * side * 120,
                    0.4, 5, 10, new Color(255, 255, 255, 210), Particle.Kind.SPLASH));
        }
        if (boosting) {
            particles.add(new Particle(rx, ry, -vx * 0.2, -vy * 0.2, 0.3, 8, 10, new Color(120, 255, 230, 210), Particle.Kind.FLAME));
        }
    }

    void damage(double amount) {
        if (!alive) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.0;
            particles.burst(x, y, 40, 190, new Color(240, 250, 255, 230), Particle.Kind.SPLASH, 8, 0.9);
            particles.burst(x, y, 12, 80, new Color(255, 255, 255, 200), Particle.Kind.FOAM, 14, 1.2);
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
        wakeCount = 0;
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    void drawWake(Graphics2D g) {
        if (wakeCount < 2) return;
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int k = 1; k < wakeCount; k++) {
            int i0 = ((wakeHead - k) % wakeX.length + wakeX.length) % wakeX.length;
            int i1 = ((wakeHead - k - 1) % wakeX.length + wakeX.length) % wakeX.length;
            if (Math.hypot(wakeX[i0] - wakeX[i1], wakeY[i0] - wakeY[i1]) > 50) continue;
            double age0 = clock - wakeT[i0], age1 = clock - wakeT[i1];
            double fade = Util.clamp(1 - age0 / 2.0, 0, 1);
            if (fade <= 0) continue;
            double spread0 = 5 + age0 * (14 + wakeS[i0] * 0.05), spread1 = 5 + age1 * (14 + wakeS[i1] * 0.05);
            g.setColor(new Color(255, 255, 255, (int) (170 * fade)));
            for (int side = -1; side <= 1; side += 2) {
                double ax = wakeX[i0] - Math.sin(wakeA[i0]) * spread0 * side, ay = wakeY[i0] + Math.cos(wakeA[i0]) * spread0 * side;
                double bx = wakeX[i1] - Math.sin(wakeA[i1]) * spread1 * side, by = wakeY[i1] + Math.cos(wakeA[i1]) * spread1 * side;
                g.draw(new Line2D.Double(ax, ay, bx, by));
            }
            g.setColor(new Color(200, 245, 255, (int) (90 * fade)));
            g.fill(new Ellipse2D.Double(wakeX[i0] - 4 - age0 * 4, wakeY[i0] - 4 - age0 * 4, 8 + age0 * 8, 8 + age0 * 8));
        }
        g.setStroke(new BasicStroke(1));
    }

    void draw(Graphics2D g, double time) {
        if (!alive || (ghostTimer > 0 && ((int) (time * 12)) % 2 == 0)) return;
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(angle);
        double sc = 1 + bob * 0.03;
        g.scale(sc, sc);
        g.rotate(Math.sin(clock * 4) * 0.04 * (1 + swellPush * 3));
        g.setColor(new Color(10, 60, 90, 80));
        g.fill(new Ellipse2D.Double(-20, -8, 44, 20));
        if (boosting) {
            g.setColor(new Color(150, 255, 235, 190));
            g.fill(new Ellipse2D.Double(-34, -5, 16, 10));
        }

        Path2D.Double hullP = new Path2D.Double();
        hullP.moveTo(24, 0);
        hullP.quadTo(18, -9, 4, -9);
        hullP.lineTo(-18, -8);
        hullP.quadTo(-21, 0, -18, 8);
        hullP.lineTo(4, 9);
        hullP.quadTo(18, 9, 24, 0);
        g.setColor(hull);
        g.fill(hullP);
        g.setColor(hull.darker());
        g.setStroke(new BasicStroke(1.4f));
        g.draw(hullP);
        g.setStroke(new BasicStroke(1));
        g.setColor(accent);
        Path2D.Double stripe = new Path2D.Double();
        stripe.moveTo(22, 0); stripe.lineTo(8, -6); stripe.lineTo(2, -6); stripe.lineTo(14, 0); stripe.lineTo(2, 6); stripe.lineTo(8, 6);
        stripe.closePath();
        g.fill(stripe);
        g.setColor(new Color(30, 30, 40));
        g.fill(new RoundRectangle2D.Double(-15, -4.5, 17, 9, 6, 6));
        g.setColor(new Color(160, 230, 255, 200));
        g.fill(new Ellipse2D.Double(5, -4, 6, 8));
        g.setColor(new Color(40, 40, 40));
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(3, -8, 3, 8));

        g.setColor(vest);
        g.fill(new Ellipse2D.Double(-11, -7, 13, 14));
        g.setStroke(new BasicStroke(2.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(220, 170, 130));
        g.draw(new Line2D.Double(-3, -5, 3, -8));
        g.draw(new Line2D.Double(-3, 5, 3, 8));
        g.setStroke(new BasicStroke(1));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(-8, -4.5, 9, 9));
        g.setColor(accent);
        g.fill(new Rectangle2D.Double(-7, -1, 7, 2));
        g.setTransform(old);

        double hp = Util.clamp(health / 100.0, 0, 1);
        int by = (int) y - 30;
        g.setColor(new Color(0, 0, 0, 110));
        g.fillRect((int) x - 17, by, 34, 5);
        g.setColor(hp > 0.5 ? new Color(90, 220, 130) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 16, by + 1, (int) (32 * hp), 3);
        if (beached) {
            g.setFont(new Font("SansSerif", Font.BOLD, 12));
            g.setColor(new Color(255, 230, 150));
            g.drawString("AGROUND!", (int) x - 28, by - 6);
        }
    }
}

class AIDriver {
    private final JetSki me;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer;
    private double reverseSteer = 1;

    AIDriver(JetSki me, Track track) { this.me = me; this.track = track; }

    InputState think(double dt, List<Islet> islets, JetSki rival) {
        InputState in = new InputState();
        in.throttle = 1;
        if (reverseTimer > 0) { reverseTimer -= dt; in.throttle = -1; in.steer = reverseSteer; return in; }
        stuckTimer = Math.abs(me.speed) < 20 && me.alive ? stuckTimer + dt : 0;
        if (stuckTimer > 1.2) { stuckTimer = 0; reverseTimer = 1.1; reverseSteer = -reverseSteer; }
        int n = track.size(), i = track.nearestIndex(me.x, me.y);
        Point2D.Double target = track.pointAtOffset(i + 20, 0);
        double diff = Util.normalizeAngle(Math.atan2(target.y - me.y, target.x - me.x) - me.angle);

        double velAng = Math.atan2(me.vy, me.vx);
        if (Math.hypot(me.vx, me.vy) > 80) diff -= Util.normalizeAngle(velAng - me.angle) * 0.6;
        for (Islet s : islets) {
            double dx = s.x - me.x, dy = s.y - me.y;
            if (Math.hypot(dx, dy) < s.r + 70) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - me.angle);
                if (Math.abs(a) < 0.8) diff += a < 0 ? 0.5 : -0.5;
            }
        }
        if (rival.alive) {
            double dx = rival.x - me.x, dy = rival.y - me.y;
            if (Math.hypot(dx, dy) < 50) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - me.angle);
                if (Math.abs(a) < 0.5) diff += a < 0 ? 0.3 : -0.3;
            }
        }
        double ahead = Math.abs(Util.normalizeAngle(track.tangentAngle((i + 60) % n) - track.tangentAngle(i)));
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double want = Util.clamp(400 - ahead * 170, 220, 430);
        in.throttle = me.speed > want + 25 ? -1 : me.speed > want ? 0 : 1;
        if (Math.abs(diff) > 1.2) in.throttle = 0.3;
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && ahead < 0.3 && boostCooldown <= 0 && Math.random() < 0.02) boostCooldown = 2.4;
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
    private final List<Islet> islets = new ArrayList<>();
    private volatile List<Swell> swells = new ArrayList<>();
    private volatile List<JetSki> skis = new ArrayList<>();
    private volatile ParticleSystem particles = new ParticleSystem();
    private volatile AIDriver ai;
    private volatile double countdownTimer, raceTime, time, finishGrace, swellTimer = 2.0;
    private final BufferedImage staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private final double[] fishX = new double[6], fishY = new double[6], fishA = new double[6];
    private final List<double[]> islandPalms = new ArrayList<>();
    private Shape island;

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        track = new Track(kidney(640, 408, 470, 244), 720, 92);
        island = track.offsetPath(track.innerSign * (track.halfWidth + 30));
        Random r = new Random(33);
        int n = track.size();
        for (int i = 0; i < n; i += 30) {
            if (r.nextDouble() < 0.6) {
                Point2D.Double p = track.pointAtOffset(i, -track.innerSign * (track.halfWidth + 50 + r.nextInt(40)));
                if (p.x > 30 && p.x < W - 30 && p.y > 125 && p.y < H - 20) islets.add(new Islet(p.x, p.y, 12 + r.nextInt(8), r.nextBoolean(), r.nextDouble() * 6));
            }
        }
        for (int k = 0; k < 9; k++) {
            Point2D.Double p = track.pointAtOffset(k * n / 9 + 20, track.innerSign * (track.halfWidth + 75 + r.nextInt(40)));
            if (island.contains(p)) islandPalms.add(new double[]{p.x, p.y, 34 + r.nextInt(14), r.nextDouble() * 6});
        }
        for (int i = 0; i < fishX.length; i++) { fishX[i] = r.nextInt(W); fishY[i] = 140 + r.nextInt(H - 160); fishA[i] = r.nextDouble() * 6.28; }
        renderStaticLayer();
    }

    private static List<Point2D.Double> kidney(double cx, double cy, double rx, double ry) {
        List<Point2D.Double> pts = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            double th = Math.PI / 2 + 2 * Math.PI * i / 1000.0;
            double d = Util.normalizeAngle(th + Math.PI / 2 + 0.25);
            double r = 1 - 0.30 * Math.exp(-d * d / 0.30) + 0.07 * Math.cos(th);
            pts.add(new Point2D.Double(cx + rx * r * Math.cos(th), cy + ry * r * Math.sin(th)));
        }
        return pts;
    }

    static void drawPalm(Graphics2D g, double x, double y, double size, double t) {
        g.setColor(new Color(0, 60, 60, 60));
        g.fill(new Ellipse2D.Double(x - size * 0.4 + 6, y - size * 0.25 + 8, size * 0.9, size * 0.5));
        g.setColor(new Color(130, 90, 50));
        g.setStroke(new BasicStroke((float) (size * 0.09), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new QuadCurve2D.Double(x, y + size * 0.1, x + size * 0.15, y - size * 0.1, x + size * 0.05, y - size * 0.3));
        double hx = x + size * 0.05, hy = y - size * 0.3;
        for (int k = 0; k < 7; k++) {
            double a = k * Math.PI * 2 / 7 + Math.sin(t * 1.5 + k) * 0.12;
            double ex = hx + Math.cos(a) * size * 0.55, ey = hy + Math.sin(a) * size * 0.45;
            double mx = hx + Math.cos(a + 0.25) * size * 0.35, my = hy + Math.sin(a + 0.25) * size * 0.3 - size * 0.06;
            g.setColor(k % 2 == 0 ? new Color(30, 140, 60) : new Color(50, 170, 80));
            g.setStroke(new BasicStroke((float) (size * 0.1), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new QuadCurve2D.Double(hx, hy, mx, my, ex, ey));
        }
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(110, 70, 30));
        g.fill(new Ellipse2D.Double(hx - 4, hy - 3, 6, 6));
        g.fill(new Ellipse2D.Double(hx, hy - 1, 6, 6));
    }

    private void renderStaticLayer() {
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 100, new Color(40, 190, 200), 0, H, new Color(20, 140, 175)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(9);

        for (int i = 0; i < 70; i++) {
            double x = r.nextInt(W), y = 110 + r.nextInt(H - 110), s = 20 + r.nextInt(60);
            g.setColor(r.nextDouble() < 0.6 ? new Color(120, 220, 210, 60) : new Color(230, 130, 140, 45));
            g.fill(new Ellipse2D.Double(x, y, s, s * 0.6));
        }

        g.setStroke(new BasicStroke((float) track.trackWidth + 18, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(20, 120, 170, 140));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(14, 96, 150));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke(1));

        g.setColor(new Color(255, 255, 255, 140));
        g.setStroke(new BasicStroke(10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(island);
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(150, 220, 210));
        g.fill(island);
        Shape sand = track.offsetPath(track.innerSign * (track.halfWidth + 40));
        g.setColor(new Color(240, 222, 170));
        g.fill(sand);
        Shape jungle = track.offsetPath(track.innerSign * (track.halfWidth + 72));
        g.setColor(new Color(70, 150, 80));
        g.fill(jungle);
        Shape old = g.getClip();
        g.setClip(jungle);
        for (int i = 0; i < 160; i++) {
            g.setColor(r.nextBoolean() ? new Color(50, 130, 60) : new Color(90, 170, 90));
            double x = 260 + r.nextInt(760), y = 230 + r.nextInt(400), s = 16 + r.nextInt(30);
            g.fill(new Ellipse2D.Double(x, y, s, s));
        }
        g.setClip(old);

        g.setColor(new Color(150, 100, 60));
        g.fill(new Rectangle2D.Double(600, 470, 60, 40));
        g.setColor(new Color(200, 170, 90));
        Path2D.Double roof = new Path2D.Double();
        roof.moveTo(590, 474); roof.lineTo(630, 446); roof.lineTo(670, 474); roof.closePath();
        g.fill(roof);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 22));
        g.setColor(new Color(255, 255, 255, 150));
        g.drawString("LAGOON GP", 568, 548);

        Point2D.Double s1 = track.pointAtOffset(0, -track.halfWidth), s2 = track.pointAtOffset(0, track.halfWidth);
        for (int k = 0; k < 10; k++) {
            for (int row = 0; row < 2; row++) {
                double t = (k + 0.5) / 10, px = s1.x + (s2.x - s1.x) * t, py = s1.y + (s2.y - s1.y) * t;
                g.setColor((k + row) % 2 == 0 ? new Color(250, 250, 250, 200) : new Color(20, 20, 30, 200));
                g.fill(new Rectangle2D.Double(px - 9.2 + row * 9.2, py - 4.6, 9.2, 9.2));
            }
        }
        g.dispose();
    }

    private void setupRace() {
        synchronized (lock) {
            ParticleSystem ps = new ParticleSystem();
            double ang = track.tangentAngle(4);
            Point2D.Double a = track.pointAtOffset(4, -22), b = track.pointAtOffset(4, 22);
            JetSki p1 = new JetSki(a.x, a.y, ang, new Color(250, 220, 40), new Color(30, 30, 40), new Color(255, 110, 40), "1", ps);
            JetSki p2 = new JetSki(b.x, b.y, ang, new Color(240, 60, 120), new Color(255, 255, 255), new Color(60, 220, 120), vsAI ? "CPU" : "2", ps);
            List<JetSki> list = new ArrayList<>();
            for (JetSki k : new JetSki[]{p1, p2}) {
                k.idx = track.nearestIndex(k.x, k.y);
                k.lastArcLen = track.cumulativeLength[k.idx];
                list.add(k);
            }
            particles = ps;
            skis = list;
            ai = vsAI ? new AIDriver(p2, track) : null;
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
        for (int i = 0; i < fishX.length; i++) {
            fishA[i] += Math.sin(time * 0.7 + i) * 0.6 * dt;
            fishX[i] += Math.cos(fishA[i]) * 40 * dt;
            fishY[i] += Math.sin(fishA[i]) * 40 * dt;
            if (fishX[i] < -20) fishX[i] = W + 20; else if (fishX[i] > W + 20) fishX[i] = -20;
            if (fishY[i] < 120) fishA[i] = Math.abs(fishA[i]); else if (fishY[i] > H + 10) fishA[i] = -Math.abs(fishA[i]);
        }

        swellTimer -= dt;
        List<Swell> next = new ArrayList<>();
        for (Swell s : swells) if (s.update(dt)) next.add(s);
        if (swellTimer <= 0 && next.size() < 2) {
            double[] dirs = {0.35, Math.PI - 0.35, Math.PI / 2 + 0.2, -0.3};
            double a = dirs[(int) (Math.random() * dirs.length)];
            double cx = Math.cos(a), cy = Math.sin(a);
            double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
            for (double[] c : new double[][]{{0, 100}, {W, 100}, {0, H}, {W, H}}) {
                double p = c[0] * cx + c[1] * cy;
                lo = Math.min(lo, p); hi = Math.max(hi, p);
            }
            next.add(new Swell(a, 95 + Math.random() * 40, 90, 230 + Math.random() * 70, lo - 60, hi + 60));
            swellTimer = 4.5 + Math.random() * 3;
        }
        swells = next;
        if (state == State.COUNTDOWN) {
            countdownTimer -= dt;
            if (countdownTimer <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        } else if (state == State.FINISHED && Math.random() < 0.25) {
            Color[] cc = {new Color(255, 80, 120), new Color(255, 220, 40), new Color(60, 220, 255), new Color(120, 255, 140)};
            particles.add(new Particle(Math.random() * W, 100, (Math.random() - 0.5) * 60, 40 + Math.random() * 80, 4, 6, 0,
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
        JetSki p1 = skis.get(0), p2 = skis.get(1);
        InputState in1 = readKeys(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = ai != null ? ai.think(dt, islets, p1)
                : readKeys(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        List<Swell> sw = swells;
        p1.update(dt, in1, track, sw);
        p2.update(dt, in2, track, sw);
        collideSkis(p1, p2);
        for (JetSki k : skis) {
            for (Islet s : islets) collideIslet(k, s);
            if (k.x < 14 || k.x > W - 14) { k.vx = -k.vx * 0.5; k.speed *= 0.6; }
            if (k.y < 112 || k.y > H - 14) { k.vy = -k.vy * 0.5; k.speed *= 0.6; }
            k.x = Util.clamp(k.x, 14, W - 14);
            k.y = Util.clamp(k.y, 112, H - 14);
            if (k.justLapped && !k.finished) {
                Point2D.Double s = track.centerline.get(0);
                particles.burst(s.x, s.y, 30, 160, new Color(255, 230, 80), Particle.Kind.CONFETTI, 5, 1.2);
            }
            if (!k.finished && k.lap >= TOTAL_LAPS) { k.finished = true; k.finishTime = raceTime; }
        }
        if (p1.finished || p2.finished) finishGrace += dt;
        if ((p1.finished && p2.finished) || finishGrace > 20) state = State.FINISHED;
    }

    private void collideSkis(JetSki a, JetSki b) {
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
            if (rel > 140) { a.spinOut(0.4); b.spinOut(0.4); }
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 14, 150, new Color(240, 250, 255, 220), Particle.Kind.SPLASH, 6, 0.5);
        }
    }

    private void collideIslet(JetSki k, Islet s) {
        if (!k.alive) return;
        double dx = k.x - s.x, dy = k.y - s.y, d = Math.hypot(dx, dy), min = k.radius() + s.r;
        if (d < min && d > 1e-4) {
            k.x += dx / d * (min - d); k.y += dy / d * (min - d);
            double impact = Math.abs(k.speed);
            if (k.bumpCooldown <= 0 && impact > 50) {
                k.damage(impact * 0.05);
                k.bumpCooldown = 0.4;
                particles.burst(k.x, k.y, 12, 120, new Color(240, 250, 255, 220), Particle.Kind.SPLASH, 6, 0.6);
            }
            k.speed *= -0.3;
            if (impact > 160) k.spinOut(0.4);
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        double t = time;
        g.drawImage(staticLayer, 0, 0, null);
        drawWater(g, t);
        for (Swell s : swells) s.draw(g, t);
        drawBuoys(g, t);
        for (double[] p : islandPalms) drawPalm(g, p[0], p[1], p[2], t + p[3]);
        for (Islet s : islets) s.draw(g, t);
        List<JetSki> ks = skis;
        for (JetSki k : ks) k.drawWake(g);
        particles.draw(g);
        for (JetSki k : ks) k.draw(g, t);
        drawHorizon(g, t);
        switch (state) {
            case MENU: drawMenu(g, t); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }

    private void drawWater(Graphics2D g, double t) {

        g.setStroke(new BasicStroke(1.5f));
        for (int row = 0; row < 16; row++) {
            double y0 = 120 + row * 38 + Math.sin(t * 0.8 + row) * 6;
            Path2D.Double p = new Path2D.Double();
            for (int x = 0; x <= W; x += 20) {
                double y = y0 + Math.sin(x * 0.02 + t * 1.6 + row * 1.7) * 5;
                if (x == 0) p.moveTo(x, y); else p.lineTo(x, y);
            }
            g.setColor(new Color(255, 255, 255, 22));
            g.draw(p);
        }
        g.setStroke(new BasicStroke(1));
        Random gr = new Random((long) (t * 4));
        for (int i = 0; i < 25; i++) {
            double x = gr.nextInt(W), y = 110 + gr.nextInt(H - 110);
            g.setColor(new Color(255, 255, 255, 120));
            g.draw(new Line2D.Double(x - 3, y, x + 3, y));
        }
        for (int i = 0; i < fishX.length; i++) {
            AffineTransform old = g.getTransform();
            g.translate(fishX[i], fishY[i]);
            g.rotate(fishA[i]);
            g.setColor(new Color(10, 70, 90, 70));
            g.fill(new Ellipse2D.Double(-9, -3, 18, 6));
            Path2D.Double tail = new Path2D.Double();
            double wag = Math.sin(t * 10 + i) * 2;
            tail.moveTo(-8, 0); tail.lineTo(-15, -4 + wag); tail.lineTo(-15, 4 + wag); tail.closePath();
            g.fill(tail);
            g.setTransform(old);
        }
    }

    private void drawBuoys(Graphics2D g, double t) {
        int n = track.size();
        for (int i = 0; i < n; i += 15) {
            for (int side = -1; side <= 1; side += 2) {
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 4));
                double bob = Math.sin(t * 3 + i * 0.3 + side) * 1.5;
                boolean inner = side * track.innerSign > 0;
                g.setColor(new Color(255, 255, 255, 110));
                g.draw(new Ellipse2D.Double(p.x - 7, p.y - 4 + bob, 14, 8));
                g.setColor(inner ? new Color(60, 200, 80) : new Color(240, 60, 50));
                g.fill(new Ellipse2D.Double(p.x - 4.5, p.y - 6 + bob, 9, 9));
                g.setColor(new Color(255, 255, 255, 200));
                g.fill(new Ellipse2D.Double(p.x - 2, p.y - 4.5 + bob, 3, 3));
            }
        }
    }

    private void drawHorizon(Graphics2D g, double t) {
        g.setPaint(new GradientPaint(0, 0, new Color(255, 170, 120), 0, 70, new Color(140, 210, 240)));
        g.fillRect(0, 0, W, 72);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(980, 54), 90, new float[]{0f, 0.3f, 1f},
                new Color[]{new Color(255, 250, 220), new Color(255, 220, 140, 180), new Color(255, 220, 140, 0)}));
        g.fill(new Ellipse2D.Double(890, -36, 180, 180));

        double p1 = (t * 4) % (W + 300), p2 = (t * 9) % (W + 300);
        g.setColor(new Color(90, 140, 150));
        for (int k = 0; k < 3; k++) {
            double x = (k * 520 + p1) % (W + 300) - 150;
            g.fill(new Arc2D.Double(x, 52, 180, 40, 0, 180, Arc2D.CHORD));
        }
        g.setPaint(new GradientPaint(0, 70, new Color(40, 150, 190), 0, 112, new Color(40, 190, 200)));
        g.fillRect(0, 70, W, 42);
        g.setColor(new Color(50, 110, 90));
        for (int k = 0; k < 2; k++) {
            double x = (k * 700 + 200 + p2) % (W + 300) - 150;
            g.fill(new Arc2D.Double(x, 60, 140, 26, 0, 180, Arc2D.CHORD));
            drawPalm(g, x + 70, 66, 26, t + k);
        }

        for (int k = 0; k < 14; k++) {
            double y = 74 + k * 3, w = 10 + k * 4 + Math.sin(t * 4 + k) * 4;
            g.setColor(new Color(255, 245, 200, 140 - k * 8));
            g.fill(new Rectangle2D.Double(980 - w / 2, y, w, 1.5));
        }

        g.setColor(new Color(40, 40, 50));
        g.setStroke(new BasicStroke(1.6f));
        for (int k = 0; k < 4; k++) {
            double x = (t * (20 + k * 6) + k * 330) % (W + 60) - 30, y = 18 + k * 9 + Math.sin(t + k) * 4;
            double flap = Math.sin(t * 6 + k) * 3;
            g.draw(new QuadCurve2D.Double(x - 8, y - flap, x - 4, y - 4, x, y));
            g.draw(new QuadCurve2D.Double(x, y, x + 4, y - 4, x + 8, y - flap));
        }
        g.setStroke(new BasicStroke(1));
        g.setPaint(new GradientPaint(0, 104, new Color(40, 190, 200, 0), 0, 120, new Color(40, 190, 200, 255)));
        g.fillRect(0, 104, W, 16);
    }

    private void centerText(Graphics2D g, String s, int y) {
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(0, 40, 60, 170));
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g, double t) {
        g.setColor(new Color(0, 40, 60, 140));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 72));
        shadowText(g, "JET SKI LAGOON", 230 + (int) (Math.sin(t * 2) * 4), new Color(255, 220, 80));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "Extreme Sports Racing #3  —  Tropical Lagoon", 275, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        shadowText(g, "[1] Two Players        [2] Vs Computer", 360, new Color(120, 255, 230));
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D + SPACE boost      P2: Arrow keys + ENTER boost", 410, Color.WHITE);
        shadowText(g, "Rolling swells sweep the lagoon and shove you sideways — steer into them.", 450, new Color(220, 250, 255));
        shadowText(g, "Stay between the buoys. Beach it on the island and you bog down in sand.", 474, new Color(220, 250, 255));
        shadowText(g, "Rocky islets hurt.  3 laps.  ESC quits.", 498, new Color(220, 250, 255));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 110));
        shadowText(g, countdownTimer > 3 ? "READY" : String.valueOf((int) Math.ceil(countdownTimer)), H / 2 + 30, new Color(255, 230, 80));
    }

    private void drawHud(Graphics2D g) {
        List<JetSki> ks = skis;
        if (ks.size() < 2) return;
        drawRiderHud(g, ks.get(0), 14, "P1");
        drawRiderHud(g, ks.get(1), W - 234, vsAI ? "CPU" : "P2");
        JetSki lead = ks.get(0).unwrappedDistance >= ks.get(1).unwrappedDistance ? ks.get(0) : ks.get(1);
        g.setColor(new Color(0, 50, 70, 170));
        g.fillRoundRect(W / 2 - 170, 10, 340, 30, 12, 12);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        g.setColor(Color.WHITE);
        centerText(g, String.format("TIME %6.1fs   LEADER: %s", raceTime, lead == ks.get(0) ? "P1" : vsAI ? "CPU" : "P2"), 31);
    }

    private void drawRiderHud(Graphics2D g, JetSki k, int x, String tag) {
        int y = 10;
        g.setColor(new Color(0, 50, 70, 170));
        g.fillRoundRect(x, y, 220, 72, 12, 12);
        g.setColor(k.hull);
        g.fillRoundRect(x, y, 8, 72, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(tag + "  LAP " + Math.min(k.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (k.finished ? "  DONE" : ""), x + 16, y + 20);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, y + 36);
        g.drawString("NOS", x + 16, y + 52);
        g.setColor(new Color(20, 60, 80));
        g.fillRect(x + 44, y + 28, 160, 9);
        g.fillRect(x + 44, y + 44, 160, 9);
        double hp = Util.clamp(k.health / 100, 0, 1);
        g.setColor(hp > 0.5 ? new Color(90, 220, 130) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect(x + 44, y + 28, (int) (160 * hp), 9);
        g.setColor(new Color(120, 255, 230));
        g.fillRect(x + 44, y + 44, (int) (160 * Util.clamp(k.boostFuel / 100, 0, 1)), 9);
        g.setFont(new Font("Monospaced", Font.BOLD, 11));
        g.setColor(k.swellPush > 0.05 ? new Color(255, 240, 150) : new Color(180, 220, 230));
        g.drawString(k.beached ? "AGROUND IN THE SAND" : k.swellPush > 0.05 ? "RIDING A SWELL!" : "SEA: CALM", x + 16, y + 66);
    }

    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(0, 40, 60, 150));
        g.fillRect(0, 0, W, H);
        List<JetSki> ks = skis;
        JetSki p1 = ks.get(0), p2 = ks.get(1);
        JetSki win = (p1.finished && p2.finished) ? (p1.finishTime <= p2.finishTime ? p1 : p2) : (p1.finished ? p1 : p2);
        String name = win == p1 ? "PLAYER 1" : vsAI ? "COMPUTER" : "PLAYER 2";
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 64));
        shadowText(g, "CHECKERED BUOY!", H / 2 - 70, new Color(255, 220, 80));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, "WINNER: " + name + String.format("  (%.1fs)", win.finishTime), H / 2 - 10, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, "Press R to race again or M for menu", H / 2 + 50, new Color(150, 255, 230));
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
