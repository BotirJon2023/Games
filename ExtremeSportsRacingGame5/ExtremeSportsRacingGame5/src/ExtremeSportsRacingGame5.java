import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.font.TextLayout;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame5 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("BMX Dirt Park - Extreme Sports Racing #5");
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
    static final int W = 1280, H = 720;
    static final double TWO_PI = Math.PI * 2;

    private Util() {}

    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static double normAngle(double a) {
        while (a > Math.PI) a -= TWO_PI;
        while (a < -Math.PI) a += TWO_PI;
        return a;
    }

    static Color alpha(Color c, double a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) clamp(a, 0, 255));
    }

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
    enum Kind { DUST, SPARK, DEBRIS, GLOW }

    double x, y, vx, vy, life, maxLife, size, growth, drag = 0.97, gravity = 0;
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
        vy += gravity * dt;
        double d = Math.pow(drag, dt * 60);
        vx *= d;
        vy *= d;
        size = Math.max(0.3, size + growth * dt);
        life -= dt;
        return life > 0;
    }

    float alpha() { return (float) Util.clamp(life / maxLife, 0, 1); }
}

class FloatText {
    double x, y, life = 1.4;
    final String text;
    final Color color;

    FloatText(double x, double y, String text, Color color) { this.x = x; this.y = y; this.text = text; this.color = color; }
}

class ParticleSystem {
    private final List<Particle> particles = new ArrayList<>();
    private final List<FloatText> texts = new ArrayList<>();
    private final Random rnd = new Random();

    synchronized void add(Particle p) { if (particles.size() < 1600) particles.add(p); }

    synchronized void addText(double x, double y, String s, Color c) { texts.add(new FloatText(x, y, s, c)); }

    synchronized void update(double dt) {
        particles.removeIf(p -> !p.update(dt));
        for (FloatText t : texts) { t.life -= dt; t.y -= 34 * dt; }
        texts.removeIf(t -> t.life <= 0);
    }

    synchronized void burst(double x, double y, int count, double speed, double life, double size, Color c, Particle.Kind k, double gravity) {
        for (int i = 0; i < count; i++) {
            double a = rnd.nextDouble() * Util.TWO_PI;
            double s = speed * (0.35 + rnd.nextDouble() * 0.8);
            Particle p = new Particle(x, y, Math.cos(a) * s, Math.sin(a) * s, life * (0.6 + rnd.nextDouble() * 0.6),
                    size * (0.6 + rnd.nextDouble() * 0.8), size * 0.5, c, k);
            p.gravity = gravity;
            add(p);
        }
    }

    synchronized void draw(Graphics2D g) {
        Composite old = g.getComposite();
        for (Particle p : particles) {
            float a = p.alpha();
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
            g.setColor(p.color);
            double s = p.size;
            switch (p.kind) {
                case SPARK:
                    g.setStroke(new BasicStroke((float) Math.max(1, s * 0.5), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Double(p.x, p.y, p.x - p.vx * 0.04, p.y - p.vy * 0.04));
                    break;
                case DEBRIS:
                    g.fill(new Rectangle2D.Double(p.x - s / 2, p.y - s / 2, s, s * 0.7));
                    break;
                case GLOW:
                    g.fill(new Ellipse2D.Double(p.x - s, p.y - s, s * 2, s * 2));
                    g.setColor(new Color(255, 255, 230));
                    g.fill(new Ellipse2D.Double(p.x - s * 0.4, p.y - s * 0.4, s * 0.8, s * 0.8));
                    break;
                default:
                    g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
            }
        }
        g.setComposite(old);
        g.setStroke(new BasicStroke(1));
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 20));
        FontMetrics fm = g.getFontMetrics();
        for (FloatText t : texts) {
            int a = (int) (255 * Util.clamp(t.life / 1.4, 0, 1));
            int tx = (int) t.x - fm.stringWidth(t.text) / 2;
            g.setColor(new Color(30, 15, 5, a));
            g.drawString(t.text, tx + 2, (int) t.y + 2);
            g.setColor(Util.alpha(t.color, a));
            g.drawString(t.text, tx, (int) t.y);
        }
    }
}

class Track {
    static final int N = 640;
    final List<Point2D.Double> centerline = new ArrayList<>();
    final List<Point2D.Double> normals = new ArrayList<>();
    double[] cumulativeLength = new double[N];
    double totalLength;
    final double halfWidth;
    double innerSign = 1;
    Path2D.Double edgeA, edgeB, mid;
    Area road;

    Track(List<Point2D.Double> raw, double width) {
        halfWidth = width / 2;
        int m = raw.size();
        double[] acc = new double[m + 1];
        for (int i = 1; i <= m; i++) acc[i] = acc[i - 1] + raw.get(i - 1).distance(raw.get(i % m));
        double tot = acc[m];
        int j = 0;
        for (int i = 0; i < N; i++) {
            double s = tot * i / N;
            while (j < m - 1 && acc[j + 1] < s) j++;
            Point2D.Double a = raw.get(j), b = raw.get((j + 1) % m);
            double seg = acc[j + 1] - acc[j];
            double f = seg < 1e-9 ? 0 : (s - acc[j]) / seg;
            centerline.add(new Point2D.Double(a.x + (b.x - a.x) * f, a.y + (b.y - a.y) * f));
        }
        for (int i = 1; i < N; i++) cumulativeLength[i] = cumulativeLength[i - 1] + centerline.get(i - 1).distance(centerline.get(i));
        totalLength = cumulativeLength[N - 1] + centerline.get(N - 1).distance(centerline.get(0));
        int right = 0;
        for (int i = 0; i < N; i++) {
            Point2D.Double prev = centerline.get((i - 1 + N) % N), next = centerline.get((i + 1) % N);
            double tx = next.x - prev.x, ty = next.y - prev.y, len = Math.max(1e-6, Math.hypot(tx, ty));
            normals.add(new Point2D.Double(-ty / len, tx / len));
            if (centerline.get(i).x > centerline.get(right).x) right = i;
        }
        innerSign = normals.get(right).x < 0 ? 1 : -1;
        edgeA = new Path2D.Double();
        edgeB = new Path2D.Double();
        mid = new Path2D.Double();
        for (int i = 0; i < N; i++) {
            Point2D.Double a = pointAtOffset(i, halfWidth), b = pointAtOffset(i, -halfWidth), c = centerline.get(i);
            if (i == 0) { edgeA.moveTo(a.x, a.y); edgeB.moveTo(b.x, b.y); mid.moveTo(c.x, c.y); }
            else { edgeA.lineTo(a.x, a.y); edgeB.lineTo(b.x, b.y); mid.lineTo(c.x, c.y); }
        }
        edgeA.closePath(); edgeB.closePath(); mid.closePath();
        road = new Area(edgeA);
        road.exclusiveOr(new Area(edgeB));
    }

    int nearestIndex(double x, double y) {
        int best = 0;
        double bd = Double.MAX_VALUE;
        for (int i = 0; i < N; i++) {
            double d = centerline.get(i).distanceSq(x, y);
            if (d < bd) { bd = d; best = i; }
        }
        return best;
    }

    double lateral(double x, double y, int idx) {
        Point2D.Double c = centerline.get(idx), n = normals.get(idx);
        return (x - c.x) * n.x + (y - c.y) * n.y;
    }

    Point2D.Double pointAtOffset(int i, double off) {
        i = ((i % N) + N) % N;
        Point2D.Double p = centerline.get(i), n = normals.get(i);
        return new Point2D.Double(p.x + n.x * off, p.y + n.y * off);
    }

    double tangentAngle(int i) {
        Point2D.Double a = centerline.get(((i - 2) % N + N) % N), b = centerline.get(((i + 2) % N + N) % N);
        return Math.atan2(b.y - a.y, b.x - a.x);
    }

    double curvatureAhead(int i, int span) {
        return Util.normAngle(tangentAngle(i + span) - tangentAngle(i));
    }
}

class Obstacle {
    enum Kind { TIRES, CONE, HAYBALE }

    final Kind kind;
    final double x, y, radius, rot;

    Obstacle(Kind kind, double x, double y, double radius, double rot) {
        this.kind = kind; this.x = x; this.y = y; this.radius = radius; this.rot = rot;
    }

    void draw(Graphics2D g) {
        AffineTransform old = g.getTransform();
        g.setColor(new Color(60, 30, 10, 80));
        g.fill(new Ellipse2D.Double(x - radius + 8, y - radius * 0.6 + 6, radius * 2.4, radius * 1.3));
        g.translate(x, y);
        g.rotate(rot);
        double r = radius;
        switch (kind) {
            case TIRES:
                for (int i = 0; i < 3; i++) {
                    double ox = (i - 1) * r * 0.55, oy = (i == 1 ? -r * 0.3 : r * 0.2);
                    g.setColor(new Color(28, 26, 26));
                    g.fill(new Ellipse2D.Double(ox - r * 0.6, oy - r * 0.6, r * 1.2, r * 1.2));
                    g.setColor(new Color(70, 66, 62));
                    g.setStroke(new BasicStroke(2));
                    g.draw(new Ellipse2D.Double(ox - r * 0.45, oy - r * 0.45, r * 0.9, r * 0.9));
                    g.setColor(new Color(120, 80, 40));
                    g.fill(new Ellipse2D.Double(ox - r * 0.25, oy - r * 0.25, r * 0.5, r * 0.5));
                }
                g.setStroke(new BasicStroke(1));
                break;
            case CONE:
                g.setColor(new Color(255, 110, 20));
                g.fill(new Ellipse2D.Double(-r, -r, r * 2, r * 2));
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke(2.5f));
                g.draw(new Ellipse2D.Double(-r * 0.55, -r * 0.55, r * 1.1, r * 1.1));
                g.setColor(new Color(255, 170, 60));
                g.fill(new Ellipse2D.Double(-r * 0.25, -r * 0.25, r * 0.5, r * 0.5));
                g.setStroke(new BasicStroke(1));
                break;
            case HAYBALE:
                g.setColor(new Color(214, 176, 92));
                g.fill(new RoundRectangle2D.Double(-r * 1.2, -r * 0.75, r * 2.4, r * 1.5, 8, 8));
                g.setColor(new Color(170, 130, 60));
                for (int i = -2; i <= 2; i++) g.draw(new Line2D.Double(i * r * 0.45, -r * 0.7, i * r * 0.45 + 3, r * 0.7));
                g.setColor(new Color(120, 70, 40));
                g.fill(new Rectangle2D.Double(-r * 0.7, -r * 0.75, 3, r * 1.5));
                g.fill(new Rectangle2D.Double(r * 0.6, -r * 0.75, 3, r * 1.5));
                break;
        }
        g.setTransform(old);
    }
}

class Ramp {
    final double x, y, ang, halfW, len = 44;

    Ramp(double x, double y, double ang, double halfW) { this.x = x; this.y = y; this.ang = ang; this.halfW = halfW; }

    boolean contains(double px, double py) {
        double dx = px - x, dy = py - y;
        double along = dx * Math.cos(ang) + dy * Math.sin(ang);
        double across = -dx * Math.sin(ang) + dy * Math.cos(ang);
        return Math.abs(across) < halfW && along > -len / 2 && along < len / 2;
    }

    void draw(Graphics2D g, double t) {
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(ang);

        g.setPaint(new GradientPaint((float) (len / 2), 0, new Color(150, 92, 48), (float) (len / 2 + 70), 0, new Color(196, 132, 70, 0)));
        g.fill(new Ellipse2D.Double(len / 2 - 10, -halfW, 90, halfW * 2));

        g.setPaint(new GradientPaint((float) (-len / 2), 0, new Color(120, 72, 36), (float) (len / 2), 0, new Color(236, 182, 112)));
        Path2D.Double deck = new Path2D.Double();
        deck.moveTo(-len / 2, -halfW + 6);
        deck.lineTo(len / 2, -halfW);
        deck.lineTo(len / 2, halfW);
        deck.lineTo(-len / 2, halfW - 6);
        deck.closePath();
        g.fill(deck);
        g.setColor(new Color(90, 50, 24, 160));
        for (double py = -halfW + 8; py < halfW - 4; py += 9) g.draw(new Line2D.Double(-len / 2 + 2, py, len / 2 - 2, py));

        int pulse = (int) (150 + 100 * Math.sin(t * 5));
        g.setColor(new Color(255, 230, 90, pulse));
        g.setStroke(new BasicStroke(4));
        g.draw(new Line2D.Double(len / 2 - 2, -halfW, len / 2 - 2, halfW));
        g.setColor(new Color(40, 20, 10));
        g.setStroke(new BasicStroke(2));
        g.draw(deck);

        g.setColor(new Color(255, 250, 230, 170));
        for (int k = -1; k <= 1; k++) {
            double cy = k * halfW * 0.5;
            g.draw(new Line2D.Double(-10, cy - 6, 0, cy));
            g.draw(new Line2D.Double(-10, cy + 6, 0, cy));
        }
        g.setStroke(new BasicStroke(1));
        g.setTransform(old);
    }
}

class Rider {
    double x, y, angle, vx, vy, speed;
    double z, vz;
    boolean airborne;
    double trickAngle;
    boolean trickActive;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true;
    double respawnTimer, spinTimer, rampCooldown, burstGlow;
    int lap;
    double lastArcLen, unwrappedDistance;
    boolean finished, justLapped;
    double finishTime = -1;
    double crankPhase;
    int cleanTricks, bails;

    final Color jersey, helmet, frame;
    final String label;
    final ParticleSystem ps;

    static final double MAX_SPEED = 370, MAX_REVERSE = -120, ACCEL = 330, BRAKE = 600, FRICTION = 120;
    static final double TURN_RATE = 3.4, GRIP = 8.5, BOOST_MULT = 1.45, RADIUS = 14;
    static final double GRAVITY = 700, TRICK_RATE = 12.0, LAND_TOL = 0.5;

    private double dustTimer;

    Rider(double x, double y, double angle, Color jersey, Color helmet, Color frame, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.jersey = jersey; this.helmet = helmet; this.frame = frame;
        this.label = label; this.ps = ps;
    }

    double remainingAirTime() {
        if (!airborne) return 0;
        return (vz + Math.sqrt(Math.max(0, vz * vz + 2 * GRAVITY * z))) / GRAVITY;
    }

    void update(double dt, InputState in, Track track, List<Ramp> ramps) {
        justLapped = false;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        rampCooldown -= dt;
        burstGlow = Math.max(0, burstGlow - dt);
        int idx = track.nearestIndex(x, y);
        boolean onTrack = Math.abs(track.lateral(x, y, idx)) < track.halfWidth;

        if (airborne) {
            updateAir(dt, in);
        } else if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 7 * dt;
            speed *= Math.pow(0.25, dt);
            boosting = false;
        } else {
            applyControls(dt, in, onTrack);
        }

        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = airborne ? 0.3 : Math.max(2.5, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 3.0);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        if (x < 12 || x > Util.W - 12) { x = Util.clamp(x, 12, Util.W - 12); vx *= -0.3; speed *= 0.5; }
        if (y < 150 || y > Util.H - 12) { y = Util.clamp(y, 150, Util.H - 12); vy *= -0.3; speed *= 0.5; }

        double s = track.cumulativeLength[track.nearestIndex(x, y)];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;

        if (!airborne && rampCooldown <= 0 && speed > 140) {
            for (Ramp r : ramps) {
                if (r.contains(x, y) && Math.cos(Util.normAngle(angle - r.ang)) > 0.35) { launch(); break; }
            }
        }
        if (!airborne) {
            if (boosting) boostFuel = Math.max(0, boostFuel - 32 * dt);
            else boostFuel = Math.min(100, boostFuel + 9 * dt);
        }
        crankPhase += speed * dt * 0.08;
        emitTrail(dt, onTrack);
    }

    private void launch() {
        airborne = true;
        z = 1;
        vz = 150 + speed * 0.42;
        trickAngle = 0;
        trickActive = false;
        boosting = false;
        ps.burst(x, y, 10, 90, 0.6, 7, new Color(196, 140, 80, 180), Particle.Kind.DUST, 0);
    }

    private void updateAir(double dt, InputState in) {
        vz -= GRAVITY * dt;
        z += vz * dt;
        angle += in.steer * 0.9 * dt;
        speed *= Math.pow(0.97, dt);
        if (!trickActive && in.boost) trickActive = true;
        if (trickActive) {
            double before = trickAngle;
            trickAngle += TRICK_RATE * dt;
            double nextFull = (Math.floor(before / Util.TWO_PI + 1e-9) + 1) * Util.TWO_PI;
            if (!in.boost && trickAngle >= nextFull) { trickAngle = nextFull; trickActive = false; }
            if (Math.random() < 0.5) {
                ps.add(new Particle(x, y - z * 0.25, (Math.random() - 0.5) * 30, (Math.random() - 0.5) * 30, 0.35, 3, -2,
                        new Color(255, 220, 120), Particle.Kind.GLOW));
            }
        }
        if (z <= 0) land();
    }

    private void land() {
        z = 0;
        vz = 0;
        airborne = false;
        rampCooldown = 0.5;
        double rem = trickAngle % Util.TWO_PI;
        boolean clean = rem < LAND_TOL || rem > Util.TWO_PI - LAND_TOL;
        int spins = (int) Math.round(trickAngle / Util.TWO_PI);
        if (trickAngle > 0.01 && !clean) {
            bails++;
            damage(28);
            spinOut(0.9);
            speed *= 0.25;
            ps.burst(x, y, 22, 160, 0.8, 8, new Color(170, 110, 60, 220), Particle.Kind.DUST, 0);
            ps.burst(x, y, 10, 200, 0.5, 3, new Color(255, 200, 120), Particle.Kind.SPARK, 0);
            ps.addText(x, y - 30, "BAIL!", new Color(255, 90, 70));
        } else if (spins > 0) {
            cleanTricks++;
            boostFuel = Math.min(100, boostFuel + 40 * spins);
            speed = Math.min(MAX_SPEED * 1.35, speed + 90 * spins);
            burstGlow = 0.8;
            ps.burst(x, y, 18, 150, 0.6, 3, new Color(255, 225, 110), Particle.Kind.SPARK, 0);
            ps.addText(x, y - 30, spins == 1 ? "CLEAN 360!" : (spins * 360) + "!!", new Color(255, 230, 90));
        } else {
            ps.burst(x, y, 8, 70, 0.5, 6, new Color(190, 130, 70, 160), Particle.Kind.DUST, 0);
        }
        trickAngle = 0;
        trickActive = false;
    }

    private void applyControls(double dt, InputState in, boolean onTrack) {
        boosting = in.boost && boostFuel > 4 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1.0) * (onTrack ? 1.0 : 0.6);
        if (burstGlow > 0) top *= 1.2;
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1.0) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt;
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        if (speed > top) speed = Math.max(top, speed - 300 * dt);
        if (!onTrack && speed > 0) speed = Math.max(0, speed - 160 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }

    private void emitTrail(double dt, boolean onTrack) {
        dustTimer -= dt;
        if (airborne || Math.hypot(vx, vy) < 40 || dustTimer > 0) return;
        dustTimer = onTrack ? 0.05 : 0.03;
        double rx = x - Math.cos(angle) * 12, ry = y - Math.sin(angle) * 12;
        Color c = onTrack ? new Color(206, 150, 92, 140) : new Color(140, 150, 80, 150);
        ps.add(new Particle(rx + (Math.random() - 0.5) * 6, ry + (Math.random() - 0.5) * 6,
                -vx * 0.12 + (Math.random() - 0.5) * 30, -vy * 0.12 + (Math.random() - 0.5) * 30,
                0.6, 5 + Math.random() * 4, 10, c, Particle.Kind.DUST));
        if (boosting) {
            ps.add(new Particle(rx, ry, -vx * 0.3 + (Math.random() - 0.5) * 40, -vy * 0.3 + (Math.random() - 0.5) * 40,
                    0.3, 3, 0, new Color(255, 200, 90), Particle.Kind.SPARK));
        }
    }

    void damage(double amount) {
        if (!alive) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.0;
            airborne = false;
            z = 0;
            ps.burst(x, y, 26, 180, 0.9, 7, new Color(150, 100, 60), Particle.Kind.DEBRIS, 120);
            ps.addText(x, y - 20, "WIPEOUT", new Color(255, 120, 90));
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = 0; vx = 0; vy = 0; z = 0; vz = 0;
        airborne = false; trickAngle = 0; trickActive = false; spinTimer = 0;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.tangentAngle(idx);
        rampCooldown = 0.6;
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    double radius() { return RADIUS; }

    void draw(Graphics2D g) {
        if (!alive) return;
        double sc = 1 + z / 200.0;

        AffineTransform old = g.getTransform();
        g.translate(x + 6 + z * 0.45, y + 4 + z * 0.3);
        g.rotate(angle + trickAngle);
        g.setColor(new Color(40, 20, 10, (int) Util.clamp(110 - z * 0.6, 30, 110)));
        g.fill(new Ellipse2D.Double(-18, -6, 40, 12));
        g.setTransform(old);

        g.translate(x, y - z * 0.35);
        g.rotate(angle + trickAngle);
        g.scale(sc, sc);
        if (boosting || burstGlow > 0) {
            g.setColor(new Color(255, 190, 70, 150));
            g.fill(new Ellipse2D.Double(-30, -5, 16, 10));
        }

        drawWheel(g, -12);
        drawWheel(g, 12);

        g.setColor(frame);
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-12, 0, 10, 0));
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new Line2D.Double(-12, 0, -2, 2.5));

        double cp = crankPhase;
        g.setColor(new Color(200, 200, 210));
        g.draw(new Line2D.Double(-1, 0, -1 + Math.cos(cp) * 4, Math.sin(cp) * 6));
        g.draw(new Line2D.Double(-1, 0, -1 - Math.cos(cp) * 4, -Math.sin(cp) * 6));

        g.setColor(new Color(40, 40, 46));
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(10, -9, 10, 9));

        g.setColor(new Color(40, 44, 60));
        g.draw(new Line2D.Double(-3, -4, -1 + Math.cos(cp) * 4, -5));
        g.draw(new Line2D.Double(-3, 4, -1 - Math.cos(cp) * 4, 5));
        g.setColor(jersey);
        g.fill(new Ellipse2D.Double(-8, -7, 14, 14));
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(1, -6, 10, -9));
        g.draw(new Line2D.Double(1, 6, 10, 9));
        g.setColor(helmet);
        g.fill(new Ellipse2D.Double(-1, -5.5, 11, 11));
        g.setColor(Color.WHITE);
        g.setStroke(new BasicStroke(1.8f));
        g.draw(new Line2D.Double(0, 0, 9, 0));
        g.setColor(new Color(30, 30, 40));
        g.fill(new Rectangle2D.Double(7, -3.5, 2.5, 7));
        g.setStroke(new BasicStroke(1));
        g.setTransform(old);

        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(new Color(20, 10, 0, 160));
        g.drawString(label, (int) x - 8 + 1, (int) (y - z * 0.35) - 21);
        g.setColor(Color.WHITE);
        g.drawString(label, (int) x - 8, (int) (y - z * 0.35) - 22);
        double hp = Util.clamp(health / 100.0, 0, 1);
        g.setColor(new Color(30, 20, 10, 160));
        g.fillRect((int) x - 14, (int) (y - z * 0.35) - 18, 28, 3);
        g.setColor(hp > 0.5 ? new Color(120, 220, 90) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 14, (int) (y - z * 0.35) - 18, (int) (28 * hp), 3);
    }

    private void drawWheel(Graphics2D g, double cx) {
        g.setColor(new Color(24, 22, 22));
        g.fill(new RoundRectangle2D.Double(cx - 7, -2.5, 14, 5, 4, 4));
        g.setColor(new Color(90, 86, 80));
        double off = (crankPhase * 3) % 4;
        for (double k = -6 + off; k < 6; k += 4) g.fill(new Rectangle2D.Double(cx + k, -3, 1.2, 6));
    }
}

class AIDriver {
    private final Rider r;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer;

    AIDriver(Rider r, Track track) { this.r = r; this.track = track; }

    InputState think(double dt, List<Obstacle> obstacles, Rider other) {
        InputState in = new InputState();
        if (r.airborne) {

            if (r.trickAngle == 0 && r.remainingAirTime() > (Util.TWO_PI / Rider.TRICK_RATE) + 0.08) in.boost = true;
            return in;
        }
        int idx = track.nearestIndex(r.x, r.y);
        Point2D.Double target = track.centerline.get((idx + 18) % Track.N);

        stuckTimer = Math.abs(r.speed) < 30 && r.spinTimer <= 0 ? stuckTimer + dt : 0;
        if (stuckTimer > 0.8) { reverseTimer = 0.7; stuckTimer = 0; }
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            double back = Util.normAngle(Math.atan2(target.y - r.y, target.x - r.x) - r.angle);
            in.throttle = -1;
            in.steer = back > 0 ? -1 : 1;
            return in;
        }
        double diff = Util.normAngle(Math.atan2(target.y - r.y, target.x - r.x) - r.angle);
        for (Obstacle o : obstacles) {
            double dx = o.x - r.x, dy = o.y - r.y, d = Math.hypot(dx, dy);
            if (d < 80) {
                double a = Util.normAngle(Math.atan2(dy, dx) - r.angle);
                if (Math.abs(a) < 0.8) diff += a < 0 ? 0.5 : -0.5;
            }
        }
        if (other != null && other.alive) {
            double dx = other.x - r.x, dy = other.y - r.y, d = Math.hypot(dx, dy);
            if (d < 50) {
                double a = Util.normAngle(Math.atan2(dy, dx) - r.angle);
                if (Math.abs(a) < 0.6) diff += a < 0 ? 0.35 : -0.35;
            }
        }
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double curve = Math.abs(track.curvatureAhead(idx, 30));
        in.throttle = Math.abs(diff) > 1.2 ? 0.2 : (curve > 1.0 && r.speed > 280 ? 0 : 1);
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && curve < 0.5 && boostCooldown <= 0 && r.boostFuel > 40) {
            in.boost = true;
            if (Math.random() < 0.02) boostCooldown = 1.2;
        }
        return in;
    }
}

class GamePanel extends JPanel implements Runnable, KeyListener {
    private static final int W = Util.W, H = Util.H, TOTAL_LAPS = 3;

    private enum State { MENU, COUNTDOWN, RACING, FINISHED }

    private volatile State state = State.MENU;
    private volatile boolean vsAI = true;
    private volatile int pendingMode = 0;
    private Thread thread;
    private volatile boolean running = true;

    private final Set<Integer> keys = Collections.synchronizedSet(new HashSet<>());
    private final Track track;
    private volatile List<Rider> riders = new ArrayList<>();
    private final List<Obstacle> obstacles = new ArrayList<>();
    private final List<Ramp> ramps = new ArrayList<>();
    private volatile ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;

    private double countdown, raceTime, time, finishGrace = -1, crowdHype;
    private final BufferedImage staticLayer, lightOverlay;

    private final double[] moteX = new double[70], moteY = new double[70], motePhase = new double[70];
    private final double[] cloudX = {80, 420, 760, 1080, 260, 900}, cloudY = {22, 40, 18, 46, 60, 66}, cloudSp = {6, 9, 5, 8, 14, 12};
    private final double[] birdX = {200, 260, 300}, birdY = {44, 54, 38};
    private final double[][] trees = {{70, 220}, {60, 520}, {1225, 260}, {1220, 600}, {640, 412}, {480, 330}, {800, 490}, {330, 330}};

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        List<Point2D.Double> raw = new ArrayList<>();
        int m = 2400;
        for (int i = 0; i < m; i++) {
            double t = Math.PI / 2 + Util.TWO_PI * i / m;
            raw.add(new Point2D.Double(640 + 500 * Math.cos(t), 412 + 300 * Math.sin(t) * (1 + 0.5 * Math.cos(2 * t))));
        }
        track = new Track(raw, 100);
        buildWorld();
        Random r = new Random(5);
        for (int i = 0; i < moteX.length; i++) { moteX[i] = r.nextDouble() * W; moteY[i] = 150 + r.nextDouble() * (H - 150); motePhase[i] = r.nextDouble() * 10; }
        staticLayer = renderStatic();
        lightOverlay = renderOverlay();
    }

    private void buildWorld() {
        int[] rampIdx = {90, 250, 410, 560};
        for (int idx : rampIdx) {
            Point2D.Double p = track.centerline.get(idx);
            ramps.add(new Ramp(p.x, p.y, track.tangentAngle(idx), track.halfWidth - 6));
        }
        Random r = new Random(55);
        for (int i = 10; i < Track.N; i += 23) {
            boolean nearRamp = false;
            for (int idx : rampIdx) if (Math.abs(i - idx) < 25) nearRamp = true;
            if (nearRamp) continue;
            double side = r.nextBoolean() ? 1 : -1;
            Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 16 + r.nextDouble() * 20));
            if (p.y < 160 || p.y > H - 20) continue;
            Obstacle.Kind k = r.nextDouble() < 0.45 ? Obstacle.Kind.TIRES : (r.nextDouble() < 0.5 ? Obstacle.Kind.HAYBALE : Obstacle.Kind.CONE);
            obstacles.add(new Obstacle(k, p.x, p.y, k == Obstacle.Kind.CONE ? 8 : 13, track.tangentAngle(i)));
        }
        int[] coneIdx = {40, 180, 330, 480, 610};
        for (int idx : coneIdx) {
            Point2D.Double p = track.pointAtOffset(idx, (r.nextBoolean() ? 1 : -1) * track.halfWidth * 0.55);
            obstacles.add(new Obstacle(Obstacle.Kind.CONE, p.x, p.y, 8, 0));
        }
    }

    private BufferedImage renderStatic() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        g.setPaint(new GradientPaint(0, 0, new Color(255, 150, 90), 0, 100, new Color(255, 214, 140)));
        g.fillRect(0, 0, W, 100);

        Random r = new Random(11);
        g.setColor(new Color(196, 120, 110));
        for (int x = 0; x < W; ) {
            int bw = 30 + r.nextInt(50), bh = 25 + r.nextInt(45);
            g.fillRect(x, 96 - bh, bw, bh);
            x += bw + r.nextInt(6);
        }

        for (int x = -10; x < W; ) {
            int bw = 40 + r.nextInt(70), bh = 18 + r.nextInt(38);
            g.setColor(new Color(120, 70, 80));
            g.fillRect(x, 98 - bh, bw, bh);
            g.setColor(new Color(255, 210, 120, 180));
            for (int wy = 98 - bh + 5; wy < 92; wy += 8)
                for (int wx = x + 4; wx < x + bw - 4; wx += 8) if (r.nextDouble() < 0.4) g.fillRect(wx, wy, 3, 4);
            x += bw + 4;
        }

        g.setPaint(new GradientPaint(0, 96, new Color(150, 140, 130), 0, 142, new Color(110, 100, 94)));
        g.fillRect(0, 96, W, 46);
        g.setColor(new Color(80, 72, 66));
        for (int x = 0; x < W; x += 80) g.drawLine(x, 96, x, 142);
        String[] tags = {"SEND IT", "BMX", "DIRT", "RAD", "BRAAP", "SHRED", "GOLD HOUR", "NO BRAKES", "FLOW"};
        Color[][] pal = {{new Color(255, 70, 140), new Color(255, 200, 60)}, {new Color(60, 200, 255), new Color(140, 90, 255)},
                {new Color(120, 240, 90), new Color(20, 160, 120)}, {new Color(255, 120, 40), new Color(255, 60, 60)}};
        int tx = 14;
        for (int i = 0; tx < W - 40; i++) {
            String s = tags[i % tags.length];
            Color[] p = pal[i % pal.length];
            Font f = new Font("SansSerif", Font.BOLD | Font.ITALIC, 26 + r.nextInt(8));
            double rot = (r.nextDouble() - 0.5) * 0.16;
            int w = drawTag(g, s, f, tx, 132, p[0], p[1], rot);
            for (int d = 0; d < 4; d++) {
                g.setColor(Util.alpha(p[0], 200));
                int dx = tx + r.nextInt(Math.max(1, w));
                g.fillRect(dx, 128, 2, 6 + r.nextInt(10));
            }
            tx += w + 18 + r.nextInt(20);
        }
        g.setColor(new Color(70, 60, 50));
        g.fillRect(0, 140, W, 6);

        g.setPaint(new GradientPaint(0, 146, new Color(160, 150, 70), 0, H, new Color(110, 118, 52)));
        g.fillRect(0, 146, W, H - 146);
        for (int i = 0; i < 5000; i++) {
            int x = r.nextInt(W), y = 146 + r.nextInt(H - 146);
            g.setColor(r.nextBoolean() ? new Color(186, 170, 90, 90) : new Color(90, 100, 40, 90));
            g.fillRect(x, y, 2, 3);
        }

        g.setColor(new Color(150, 146, 140));
        g.fill(new Ellipse2D.Double(870, 352, 150, 120));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(945, 412), 70, new float[]{0f, 1f},
                new Color[]{new Color(110, 106, 104), new Color(176, 170, 162)}));
        g.fill(new Ellipse2D.Double(882, 362, 126, 100));
        g.setColor(new Color(230, 220, 200));
        g.setStroke(new BasicStroke(3));
        g.draw(new Ellipse2D.Double(870, 352, 150, 120));

        g.setColor(new Color(130, 122, 114));
        g.fillRect(250, 395, 120, 34);
        drawTag(g, "PARK", new Font("SansSerif", Font.BOLD | Font.ITALIC, 24), 262, 422, new Color(255, 90, 160), new Color(90, 210, 255), -0.05);

        for (double[] t : trees) {
            AffineTransform o = g.getTransform();
            g.translate(t[0] + 40, t[1] + 26);
            g.rotate(0.45);
            g.setColor(new Color(50, 40, 10, 90));
            g.fill(new Ellipse2D.Double(-50, -16, 100, 32));
            g.setTransform(o);
        }

        g.setStroke(new BasicStroke((float) (track.halfWidth * 2 + 16), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(150, 88, 44));
        g.draw(track.mid);
        g.setPaint(new TexturePaint(dirtTexture(r), new Rectangle(0, 0, 64, 64)));
        g.fill(track.road);
        g.setStroke(new BasicStroke(5));
        g.setColor(new Color(120, 66, 30));
        g.draw(track.edgeA);
        g.draw(track.edgeB);

        g.setStroke(new BasicStroke(22, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(160, 96, 50, 70));
        g.draw(track.mid);

        g.setStroke(new BasicStroke(1.5f));
        g.setColor(new Color(110, 60, 28, 120));
        for (int lane = -2; lane <= 2; lane++) {
            Path2D.Double p = new Path2D.Double();
            for (int i = 0; i <= Track.N; i++) {
                Point2D.Double q = track.pointAtOffset(i, lane * 14 + Math.sin(i * 0.05 + lane) * 3);
                if (i == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
            }
            g.draw(p);
        }

        Point2D.Double a = track.pointAtOffset(0, track.halfWidth), b = track.pointAtOffset(0, -track.halfWidth);
        int sq = 10;
        for (int i = 0; i < sq; i++) {
            for (int k = 0; k < 2; k++) {
                double f0 = i / (double) sq;
                double px = b.x + (a.x - b.x) * f0, py = b.y + (a.y - b.y) * f0;
                double ang = track.tangentAngle(0);
                g.setColor((i + k) % 2 == 0 ? Color.WHITE : new Color(20, 20, 20));
                g.fill(new Rectangle2D.Double(px + Math.cos(ang) * (k * 7 - 7) - 3.5, py + Math.sin(ang) * (k * 7 - 7) - 5, 7, 10));
            }
        }
        g.setColor(new Color(60, 40, 30));
        g.fill(new Ellipse2D.Double(a.x - 5, a.y - 5, 10, 10));
        g.fill(new Ellipse2D.Double(b.x - 5, b.y - 5, 10, 10));

        for (int x = 120; x < W; x += 260) {
            g.setColor(new Color(110, 70, 40));
            g.fillRect(x, 690, 46, 9);
            g.setColor(new Color(60, 50, 40));
            g.fillRect(x + 4, 699, 3, 6);
            g.fillRect(x + 39, 699, 3, 6);
        }
        g.dispose();
        return img;
    }

    private BufferedImage dirtTexture(Random r) {
        BufferedImage t = new BufferedImage(64, 64, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = t.createGraphics();
        g.setColor(new Color(194, 128, 70));
        g.fillRect(0, 0, 64, 64);
        for (int i = 0; i < 160; i++) {
            int c = r.nextInt(40);
            g.setColor(new Color(170 + c, 108 + c / 2, 56 + c / 3));
            g.fillOval(r.nextInt(64), r.nextInt(64), 2 + r.nextInt(3), 2 + r.nextInt(2));
        }
        g.dispose();
        return t;
    }

    private int drawTag(Graphics2D g, String s, Font f, int x, int y, Color c1, Color c2, double rot) {
        TextLayout tl = new TextLayout(s, f, g.getFontRenderContext());
        Shape outline = tl.getOutline(null);
        AffineTransform o = g.getTransform();
        g.translate(x, y);
        g.rotate(rot);
        Rectangle2D bb = outline.getBounds2D();
        g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(20, 16, 24));
        g.draw(outline);
        g.setPaint(new GradientPaint(0, (float) bb.getMinY(), c1, 0, (float) bb.getMaxY(), c2));
        g.fill(outline);
        g.setStroke(new BasicStroke(1.2f));
        g.setColor(new Color(255, 255, 255, 170));
        g.draw(outline);
        g.setTransform(o);
        g.setStroke(new BasicStroke(1));
        return (int) bb.getWidth();
    }

    private BufferedImage renderOverlay() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(255, 170, 60, 60), W, H, new Color(120, 40, 80, 50)));
        g.fillRect(0, 0, W, H);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), W * 0.75f, new float[]{0.55f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(60, 20, 0, 120)}));
        g.fillRect(0, 0, W, H);
        g.dispose();
        return img;
    }

    void start() {
        thread = new Thread(this, "bmx-loop");
        thread.setDaemon(true);
        thread.start();
    }

    @Override
    public void run() {
        long last = System.nanoTime();
        double acc = 0, dt = 1.0 / 60.0;
        while (running) {
            long now = System.nanoTime();
            double ft = Math.min(0.25, (now - last) / 1e9);
            last = now;
            acc += ft;
            while (acc >= dt) { update(dt); acc -= dt; }
            repaint();
            long sleep = 16 - (System.nanoTime() - now) / 1_000_000;
            try { if (sleep > 0) Thread.sleep(sleep); } catch (InterruptedException e) { return; }
        }
    }

    private void setupRace(boolean ai) {
        vsAI = ai;
        ParticleSystem ps = new ParticleSystem();
        double ang = track.tangentAngle(2);
        Point2D.Double p1 = track.pointAtOffset(2, -22), p2 = track.pointAtOffset(2, 22);
        Rider a = new Rider(p1.x, p1.y, ang, new Color(230, 60, 80), new Color(255, 220, 60), new Color(40, 220, 200), "P1", ps);
        Rider b = new Rider(p2.x, p2.y, ang, new Color(60, 120, 240), new Color(250, 250, 250), new Color(255, 120, 30), ai ? "CPU" : "P2", ps);
        a.lastArcLen = track.cumulativeLength[track.nearestIndex(a.x, a.y)];
        b.lastArcLen = track.cumulativeLength[track.nearestIndex(b.x, b.y)];
        List<Rider> list = new ArrayList<>();
        list.add(a);
        list.add(b);
        this.ai = ai ? new AIDriver(b, track) : null;
        particles = ps;
        riders = list;
        countdown = 3.999;
        raceTime = 0;
        finishGrace = -1;
        state = State.COUNTDOWN;
    }

    private void update(double dt) {
        time += dt;
        crowdHype = Math.max(0, crowdHype - dt * 0.6);
        int pm = pendingMode;
        if (pm != 0) { pendingMode = 0; setupRace(pm == 2); }
        updateAmbient(dt);
        if (state == State.COUNTDOWN) {
            countdown -= dt;
            if (countdown <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        }
        particles.update(dt);
    }

    private void updateAmbient(double dt) {
        for (int i = 0; i < cloudX.length; i++) { cloudX[i] += cloudSp[i] * dt; if (cloudX[i] > W + 120) cloudX[i] = -160; }
        for (int i = 0; i < birdX.length; i++) { birdX[i] += 38 * dt; if (birdX[i] > W + 40) birdX[i] = -40 - i * 30; }
        for (int i = 0; i < moteX.length; i++) {
            motePhase[i] += dt;
            moteX[i] += (8 + Math.sin(motePhase[i]) * 6) * dt;
            moteY[i] += Math.cos(motePhase[i] * 0.7) * 5 * dt - 2 * dt;
            if (moteX[i] > W) moteX[i] = 0;
            if (moteY[i] < 150) moteY[i] = H;
        }
    }

    private InputState readInput(int up, int down, int left, int right, int boost) {
        InputState in = new InputState();
        in.throttle = keys.contains(up) ? 1 : keys.contains(down) ? -1 : 0;
        in.steer = keys.contains(left) ? -1 : keys.contains(right) ? 1 : 0;
        in.boost = keys.contains(boost);
        return in;
    }

    private void updateRace(double dt) {
        raceTime += dt;
        List<Rider> rs = riders;
        Rider a = rs.get(0), b = rs.get(1);
        InputState in1 = readInput(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = vsAI && ai != null ? ai.think(dt, obstacles, a)
                : readInput(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        if (a.finished) in1 = new InputState();
        if (b.finished) in2 = new InputState();
        int clean = a.cleanTricks + b.cleanTricks;
        a.update(dt, in1, track, ramps);
        b.update(dt, in2, track, ramps);
        if (a.cleanTricks + b.cleanTricks > clean) crowdHype = 1.5;
        collideRiders(a, b);
        for (Obstacle o : obstacles) { collideObstacle(a, o); collideObstacle(b, o); }
        Point2D.Double sp = track.centerline.get(0);
        for (Rider r : rs) {
            if (r.justLapped && !r.finished) {
                ParticleSystem ps = particles;
                ps.burst(sp.x, sp.y, 30, 200, 0.9, 4, new Color(255, 220, 100), Particle.Kind.SPARK, 60);
                ps.addText(sp.x, sp.y - 40, r.label + (r.lap >= TOTAL_LAPS ? " FINISH!" : " LAP " + (r.lap + 1)), new Color(255, 255, 220));
            }
            if (!r.finished && r.lap >= TOTAL_LAPS) {
                r.finished = true;
                r.finishTime = raceTime;
                if (finishGrace < 0) finishGrace = 15;
            }
        }
        if (finishGrace > 0) {
            finishGrace -= dt;
            if (finishGrace <= 0) state = State.FINISHED;
        }
        if (a.finished && b.finished) state = State.FINISHED;
    }

    private void collideRiders(Rider a, Rider b) {
        if (!a.alive || !b.alive || a.airborne || b.airborne) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = a.radius() + b.radius();
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
            a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
            double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
            if (rel > 70) {
                a.damage(rel * 0.03);
                b.damage(rel * 0.03);
            }
            double t = a.speed;
            a.speed = b.speed * 0.6;
            b.speed = t * 0.6;
            if (rel > 140) { a.spinOut(0.4); b.spinOut(0.4); }
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 8, 140, 0.3, 3, new Color(255, 220, 140), Particle.Kind.SPARK, 0);
        }
    }

    private void collideObstacle(Rider r, Obstacle o) {
        if (!r.alive || r.z > 6) return;
        double dx = r.x - o.x, dy = r.y - o.y, d = Math.hypot(dx, dy), min = r.radius() + o.radius;
        if (d < min && d > 1e-4) {
            r.x += dx / d * (min - d);
            r.y += dy / d * (min - d);
            double impact = Math.abs(r.speed);
            r.damage(impact * (o.kind == Obstacle.Kind.CONE ? 0.015 : 0.045));
            r.speed *= o.kind == Obstacle.Kind.CONE ? 0.7 : -0.3;
            if (o.kind != Obstacle.Kind.CONE && impact > 120) r.spinOut(0.4);
            particles.burst(o.x, o.y, 8, 100, 0.4, 4, o.kind == Obstacle.Kind.HAYBALE ? new Color(230, 200, 110) : new Color(80, 70, 60),
                    Particle.Kind.DEBRIS, 80);
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.drawImage(staticLayer, 0, 0, null);
        drawSkyAnimation(g);
        for (Ramp r : ramps) r.draw(g, time);
        for (Obstacle o : obstacles) o.draw(g);
        drawCrowd(g);
        ParticleSystem ps = particles;
        List<Rider> rs = riders;
        for (Rider r : rs) if (!r.airborne) r.draw(g);
        ps.draw(g);
        for (Rider r : rs) if (r.airborne) r.draw(g);
        drawTrees(g);
        drawLight(g);
        g.drawImage(lightOverlay, 0, 0, null);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, rs); drawCountdown(g); break;
            case RACING: drawHud(g, rs); break;
            case FINISHED: drawHud(g, rs); drawFinish(g, rs); break;
        }
    }

    private void drawSkyAnimation(Graphics2D g) {
        Shape clip = g.getClip();
        g.setClip(0, 0, W, 96);
        float pulse = (float) (1 + 0.05 * Math.sin(time * 1.3));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(150, 84), 160 * pulse, new float[]{0f, 0.25f, 1f},
                new Color[]{new Color(255, 250, 220, 255), new Color(255, 200, 110, 170), new Color(255, 150, 90, 0)}));
        g.fillRect(0, 0, 420, 96);
        for (int i = 0; i < cloudX.length; i++) {
            g.setColor(new Color(255, 200, 170, i < 4 ? 120 : 170));
            double s = i < 4 ? 1 : 1.4;
            g.fill(new Ellipse2D.Double(cloudX[i], cloudY[i], 90 * s, 14 * s));
            g.fill(new Ellipse2D.Double(cloudX[i] + 24 * s, cloudY[i] - 7 * s, 50 * s, 16 * s));
        }
        g.setColor(new Color(70, 40, 50));
        g.setStroke(new BasicStroke(1.6f));
        for (int i = 0; i < birdX.length; i++) {
            double flap = Math.sin(time * 9 + i) * 4;
            g.draw(new Line2D.Double(birdX[i] - 6, birdY[i] - flap, birdX[i], birdY[i]));
            g.draw(new Line2D.Double(birdX[i], birdY[i], birdX[i] + 6, birdY[i] - flap));
        }
        g.setStroke(new BasicStroke(1));
        g.setClip(clip);
    }

    private void drawTrees(Graphics2D g) {
        for (int i = 0; i < trees.length; i++) {
            double tx = trees[i][0], ty = trees[i][1];
            double sway = Math.sin(time * 1.1 + i) * 3;
            g.setColor(new Color(70, 90, 30));
            g.fill(new Ellipse2D.Double(tx - 30 + sway, ty - 30, 60, 56));
            g.setColor(new Color(120, 140, 40));
            g.fill(new Ellipse2D.Double(tx - 22 + sway * 1.3, ty - 26, 40, 36));
            g.setColor(new Color(230, 190, 80, 150));
            g.fill(new Ellipse2D.Double(tx - 18 + sway * 1.5, ty - 24, 20, 14));
        }
    }

    private void drawLight(Graphics2D g) {
        Composite old = g.getComposite();
        for (int i = 0; i < 4; i++) {
            float a = (float) (0.06 + 0.03 * Math.sin(time * 0.7 + i * 1.7));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, a));
            g.setColor(new Color(255, 230, 150));
            Path2D.Double beam = new Path2D.Double();
            double x0 = 60 + i * 140;
            beam.moveTo(x0, 96);
            beam.lineTo(x0 + 60, 96);
            beam.lineTo(x0 + 700, H);
            beam.lineTo(x0 + 520, H);
            beam.closePath();
            g.fill(beam);
        }
        g.setComposite(old);
        for (int i = 0; i < moteX.length; i++) {
            int a = (int) (110 + 100 * Math.sin(motePhase[i] * 2.3));
            g.setColor(new Color(255, 240, 190, Math.max(0, a)));
            g.fill(new Ellipse2D.Double(moteX[i], moteY[i], 2.4, 2.4));
        }
    }

    private void drawCrowd(Graphics2D g) {
        Random r = new Random(3);
        double hype = 2 + crowdHype * 6;
        for (int x = 20; x < W - 20; x += 22) {
            double bob = Math.abs(Math.sin(time * (3 + crowdHype * 4) + x * 0.37)) * hype;
            Color shirt = Color.getHSBColor(r.nextFloat(), 0.6f, 0.85f);
            g.setColor(shirt);
            g.fill(new Ellipse2D.Double(x - 7, 703 - bob * 0.5, 14, 12));
            g.setColor(new Color(240, 190, 150));
            g.fill(new Ellipse2D.Double(x - 4, 698 - bob, 8, 8));
            if (crowdHype > 0.3) {
                g.setColor(shirt);
                g.draw(new Line2D.Double(x - 6, 704 - bob * 0.5, x - 9, 694 - bob));
                g.draw(new Line2D.Double(x + 6, 704 - bob * 0.5, x + 9, 694 - bob));
            }
        }
    }

    private void centerText(Graphics2D g, String s, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(40, 15, 0, 200));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(30, 10, 0, 150));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 74));
        double bounce = Math.sin(time * 3) * 6;
        shadowText(g, "BMX DIRT PARK", (int) (220 + bounce), new Color(255, 200, 80));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "EXTREME SPORTS RACING #5  -  Golden Hour Urban Dirt Park", 262, new Color(255, 240, 220));
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        shadowText(g, "[1]  Two Players          [2]  vs Computer", 350, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D  +  SPACE boost        P2: Arrow keys  +  ENTER boost", 400, new Color(255, 230, 200));
        shadowText(g, "Hit the glowing kickers. In the air HOLD BOOST to spin a 360.", 450, new Color(255, 220, 120));
        shadowText(g, "Release in time and land clean = boost refill + speed burst.  Land mid-spin = BAIL.", 476, new Color(255, 220, 120));
        shadowText(g, "3 laps  |  ESC quits", 530, new Color(230, 210, 190));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 110));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        double frac = countdown - Math.floor(countdown);
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Util.clamp(0.4 + frac, 0, 1)));
        shadowText(g, txt, H / 2 + 30, new Color(255, 210, 80));
        g.setComposite(old);
    }

    private void drawHud(Graphics2D g, List<Rider> rs) {
        if (rs.size() < 2) return;
        Rider a = rs.get(0), b = rs.get(1);
        drawRiderPanel(g, a, 14);
        drawRiderPanel(g, b, W - 234);
        g.setColor(new Color(40, 20, 10, 170));
        g.fillRoundRect(W / 2 - 150, 8, 300, 40, 14, 14);
        g.setFont(new Font("Monospaced", Font.BOLD, 18));
        g.setColor(Color.WHITE);
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? a.label : b.label;
        centerText(g, String.format("TIME %6.1fs   LEAD %s", raceTime, lead), 34);
    }

    private void drawRiderPanel(Graphics2D g, Rider r, int x) {
        g.setColor(new Color(40, 20, 10, 175));
        g.fillRoundRect(x, 8, 220, 80, 14, 14);
        g.setColor(r.jersey);
        g.fillRoundRect(x, 8, 8, 80, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(r.label + "  LAP " + Math.min(r.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (r.finished ? "  DONE" : ""), x + 16, 28);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, 45);
        g.drawString("BST", x + 16, 61);
        bar(g, x + 44, 37, 166, 9, r.health / 100.0, r.health > 50 ? new Color(120, 220, 90) : r.health > 25 ? Color.ORANGE : Color.RED);
        bar(g, x + 44, 53, 166, 9, r.boostFuel / 100.0, new Color(255, 190, 60));
        String st = r.airborne ? (r.trickActive ? "SPINNING " + (int) Math.toDegrees(r.trickAngle) + "" : "AIR!") : "clean " + r.cleanTricks + "  bails " + r.bails;
        g.setColor(r.airborne ? new Color(255, 230, 120) : new Color(230, 210, 190));
        g.drawString(st, x + 16, 80);
    }

    private void bar(Graphics2D g, int x, int y, int w, int h, double frac, Color c) {
        g.setColor(new Color(20, 10, 5, 200));
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(c);
        g.fillRoundRect(x, y, (int) (w * Util.clamp(frac, 0, 1)), h, 6, 6);
    }

    private void drawFinish(Graphics2D g, List<Rider> rs) {
        g.setColor(new Color(30, 10, 0, 170));
        g.fillRect(0, 0, W, H);
        Rider a = rs.get(0), b = rs.get(1);
        Rider win;
        if (a.finished && b.finished) win = a.finishTime <= b.finishTime ? a : b;
        else win = a.finished ? a : b;
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 60));
        shadowText(g, "RACE OVER", H / 2 - 80, new Color(255, 210, 90));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, "WINNER: " + win.label + String.format("  (%.1fs)", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, "Clean tricks  P1 " + a.cleanTricks + "  /  " + b.label + " " + b.cleanTricks, H / 2 + 24, new Color(255, 230, 180));
        shadowText(g, "R = rematch     M = menu", H / 2 + 70, new Color(255, 230, 200));
    }

    @Override
    public void keyPressed(KeyEvent e) {
        int k = e.getKeyCode();
        keys.add(k);
        if (state == State.MENU) {
            if (k == KeyEvent.VK_1) pendingMode = 1;
            if (k == KeyEvent.VK_2) pendingMode = 2;
        } else if (state == State.FINISHED) {
            if (k == KeyEvent.VK_R) pendingMode = vsAI ? 2 : 1;
            if (k == KeyEvent.VK_M) state = State.MENU;
        }
        if (k == KeyEvent.VK_ESCAPE) System.exit(0);
    }

    @Override
    public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }

    @Override
    public void keyTyped(KeyEvent e) {}
}
