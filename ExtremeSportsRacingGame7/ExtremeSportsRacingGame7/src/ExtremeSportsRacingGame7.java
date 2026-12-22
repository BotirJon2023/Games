import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame7 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Forest Rally Finland - Extreme Sports Racing #7");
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

class Corner {
    final int start, end, dir, severity;
    final boolean longCorner;

    Corner(int start, int end, int dir, int severity, boolean longCorner) {
        this.start = start; this.end = end; this.dir = dir; this.severity = severity; this.longCorner = longCorner;
    }

    String call() { return (dir > 0 ? "Right " : "Left ") + severity + (longCorner ? " long" : ""); }
}

class Crest {
    final int idx;
    final double x, y, ang, halfW, len = 40;

    Crest(Track t, int idx) {
        this.idx = idx;
        Point2D.Double p = t.centerline.get(idx);
        x = p.x; y = p.y; ang = t.tangentAngle(idx); halfW = t.halfWidth;
    }

    boolean contains(double px, double py) {
        double dx = px - x, dy = py - y;
        double along = dx * Math.cos(ang) + dy * Math.sin(ang), across = -dx * Math.sin(ang) + dy * Math.cos(ang);
        return Math.abs(across) < halfW && Math.abs(along) < len / 2;
    }

    void draw(Graphics2D g) {
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(ang);
        g.setPaint(new GradientPaint((float) -len, 0, new Color(120, 104, 86, 0), 0, 0, new Color(214, 196, 160, 200)));
        g.fill(new Rectangle2D.Double(-len, -halfW, len, halfW * 2));
        g.setPaint(new GradientPaint(0, 0, new Color(214, 196, 160, 200), (float) (len * 1.4), 0, new Color(60, 52, 44, 0)));
        g.fill(new Rectangle2D.Double(0, -halfW, len * 1.4, halfW * 2));
        g.setTransform(old);
    }

    void drawSigns(Graphics2D g, double t) {
        for (int s = -1; s <= 1; s += 2) {
            double bx = x - Math.cos(ang) * 46 + Math.cos(ang + Math.PI / 2) * s * (halfW + 16);
            double by = y - Math.sin(ang) * 46 + Math.sin(ang + Math.PI / 2) * s * (halfW + 16);
            AffineTransform old = g.getTransform();
            g.translate(bx, by);
            g.rotate(ang);
            g.setColor(new Color(0, 0, 0, 90));
            g.fill(new Rectangle2D.Double(-6, -9, 20, 20));
            g.setColor(new Color(250, 210, 40));
            g.fill(new Rectangle2D.Double(-9, -11, 20, 20));
            g.setColor(new Color(20, 20, 20));
            g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double blink = Math.sin(t * 6 + s) > 0 ? 1 : 0.6;
            g.setColor(new Color(20, 20, 20, (int) (255 * blink)));
            g.draw(new Line2D.Double(-5, -6, 2, -1));
            g.draw(new Line2D.Double(2, -1, -5, 4));
            g.draw(new Line2D.Double(1, -6, 8, -1));
            g.draw(new Line2D.Double(8, -1, 1, 4));
            g.setStroke(new BasicStroke(1));
            g.setTransform(old);
        }
    }
}

class Obstacle {
    final double x, y, radius;
    final boolean rock;

    Obstacle(double x, double y, double radius, boolean rock) { this.x = x; this.y = y; this.radius = radius; this.rock = rock; }

    void draw(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 80));
        g.fill(new Ellipse2D.Double(x - radius + 4, y - radius + 5, radius * 2, radius * 2));
        if (rock) {
            g.setColor(new Color(110, 112, 116));
            g.fill(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 1.8));
            g.setColor(new Color(150, 152, 156));
            g.fill(new Ellipse2D.Double(x - radius * 0.6, y - radius * 0.8, radius, radius * 0.8));
            g.setColor(new Color(90, 120, 60, 160));
            g.fill(new Ellipse2D.Double(x, y, radius * 0.8, radius * 0.5));
        } else {
            g.setColor(new Color(232, 232, 226));
            g.fill(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 2));
            g.setColor(new Color(200, 200, 194));
            g.draw(new Ellipse2D.Double(x - radius * 0.6, y - radius * 0.6, radius * 1.2, radius * 1.2));
            g.setColor(new Color(40, 90, 200));
            g.fill(new Rectangle2D.Double(x - radius, y - 2, radius * 2, 4));
        }
    }
}

class RallyCar {
    double x, y, angle, vx, vy, speed, z, vz;
    boolean airborne, braking;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true;
    double respawnTimer, spinTimer, crestCooldown;
    int lap, jumps;
    double lastArcLen, unwrappedDistance;
    boolean finished, justLapped;
    double finishTime = -1;
    final Color body, stripe;
    final String label, number;
    final ParticleSystem ps;

    static final double MAX_SPEED = 410, MAX_REVERSE = -150, ACCEL = 310, BRAKE = 600, FRICTION = 120;
    static final double TURN_RATE = 2.9, GRIP = 6.2, BOOST_MULT = 1.45, RADIUS = 16, GRAVITY = 900;

    private double fxTimer;

    RallyCar(double x, double y, double angle, Color body, Color stripe, String label, String number, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle; this.body = body; this.stripe = stripe;
        this.label = label; this.number = number; this.ps = ps;
    }

    void update(double dt, InputState in, Track track, List<Crest> crests) {
        justLapped = false;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        crestCooldown -= dt;
        int idx = track.nearestIndex(x, y);
        boolean onTrack = Math.abs(track.lateral(x, y, idx)) < track.halfWidth;
        braking = false;
        if (airborne) {
            vz -= GRAVITY * dt;
            z += vz * dt;
            boosting = false;
            if (z <= 0) land(onTrack);
        } else if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 6 * dt;
            speed *= Math.pow(0.3, dt);
            boosting = false;
        } else {
            applyControls(dt, in, onTrack);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = airborne ? 0 : Math.max(1.8, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 3.2);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        if (x < 12 || x > Util.W - 12) { x = Util.clamp(x, 12, Util.W - 12); speed *= 0.5; vx *= -0.3; }
        if (y < 12 || y > Util.H - 12) { y = Util.clamp(y, 12, Util.H - 12); speed *= 0.5; vy *= -0.3; }

        double s = track.cumulativeLength[track.nearestIndex(x, y)];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int nl = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (nl > lap) justLapped = true;
        lap = nl;

        if (!airborne && crestCooldown <= 0 && speed > 170) {
            for (Crest c : crests) {
                if (c.contains(x, y) && Math.cos(Util.normAngle(angle - c.ang)) > 0.3) {
                    airborne = true;
                    z = 1;
                    vz = 60 + speed * 0.5;
                    jumps++;
                    ps.burst(x, y, 8, 70, 0.6, 8, new Color(190, 176, 150, 150), Particle.Kind.DUST, 0);
                    break;
                }
            }
        }
        if (boosting) boostFuel = Math.max(0, boostFuel - 30 * dt);
        else boostFuel = Math.min(100, boostFuel + 9 * dt);
        emitFx(dt, onTrack);
    }

    private void land(boolean onTrack) {
        z = 0;
        vz = 0;
        airborne = false;
        crestCooldown = 0.5;
        ps.burst(x, y, 16, 110, 0.7, 9, new Color(170, 156, 130, 170), Particle.Kind.DUST, 0);
        if (!onTrack) {
            damage(14);
            spinOut(0.6);
            speed *= 0.5;
            ps.addText(x, y - 28, "OFF INTO THE TREES!", new Color(255, 160, 110));
        } else if (speed > MAX_SPEED * 1.1) {
            damage(5);
            ps.addText(x, y - 28, "BIG AIR!", new Color(255, 220, 140));
        } else {
            ps.addText(x, y - 28, "FLAT OUT!", new Color(200, 230, 255));
        }
    }

    private void applyControls(double dt, InputState in, boolean onTrack) {
        boosting = in.boost && boostFuel > 4 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1.0) * (onTrack ? 1.0 : 0.5);
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1.0) * dt;
        else if (in.throttle < -0.05) { speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt; braking = speed > 0; }
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        if (speed > top) speed = Math.max(top, speed - 320 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }

    private void emitFx(double dt, boolean onTrack) {
        fxTimer -= dt;
        double sp = Math.hypot(vx, vy);
        if (airborne || sp < 40 || fxTimer > 0) return;
        fxTimer = 0.035;
        double slip = Math.abs(Util.normAngle(Math.atan2(vy, vx) - angle));
        double rx = x - Math.cos(angle) * 15, ry = y - Math.sin(angle) * 15;
        Color c = onTrack ? new Color(176, 160, 130, 130) : new Color(70, 90, 50, 140);
        ps.add(new Particle(rx + (Math.random() - 0.5) * 12, ry + (Math.random() - 0.5) * 12,
                -vx * 0.15 + (Math.random() - 0.5) * 30, -vy * 0.15 + (Math.random() - 0.5) * 30,
                0.8, 7 + Math.random() * 6, 14, c, Particle.Kind.DUST));
        if (slip > 0.25 && onTrack) {
            for (int i = 0; i < 2; i++) {
                double a = angle + Math.PI + (Math.random() - 0.5) * 1.6;
                double v = 90 + Math.random() * 120;
                ps.add(new Particle(rx, ry, Math.cos(a) * v, Math.sin(a) * v, 0.45, 2.5, 0, new Color(150, 140, 120), Particle.Kind.DEBRIS));
            }
        }
        if (boosting) ps.add(new Particle(rx, ry, -vx * 0.3, -vy * 0.3, 0.25, 4, 0, new Color(120, 200, 255), Particle.Kind.SPARK));
    }

    void damage(double amt) {
        if (!alive) return;
        health -= amt;
        if (health <= 0) {
            health = 0;
            alive = false;
            airborne = false;
            z = 0;
            respawnTimer = 2.2;
            ps.burst(x, y, 24, 160, 0.9, 6, new Color(120, 120, 120), Particle.Kind.DEBRIS, 0);
            ps.burst(x, y, 16, 80, 1.4, 16, new Color(50, 50, 55, 170), Particle.Kind.DUST, 0);
            ps.addText(x, y - 22, "STAGE DAMAGE!", new Color(255, 120, 90));
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = 0; vx = 0; vy = 0; spinTimer = 0; z = 0; vz = 0; airborne = false;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.tangentAngle(idx);
        crestCooldown = 0.6;
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    double radius() { return RADIUS; }

    void drawBeams(Graphics2D g) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        g.translate(x, y - z * 0.3);
        g.rotate(angle);
        g.setPaint(new GradientPaint(18, 0, new Color(255, 250, 210, 110), 190, 0, new Color(255, 250, 210, 0)));
        Path2D.Double cone = new Path2D.Double();
        cone.moveTo(18, -8);
        cone.lineTo(190, -70);
        cone.lineTo(190, 70);
        cone.lineTo(18, 8);
        cone.closePath();
        g.fill(cone);
        g.setTransform(old);
    }

    void draw(Graphics2D g) {
        if (!alive) return;
        double sc = 1 + z / 160.0;
        AffineTransform old = g.getTransform();
        g.translate(x + 5 + z * 0.5, y + 6 + z * 0.4);
        g.rotate(angle);
        g.setColor(new Color(0, 0, 0, (int) Util.clamp(120 - z, 40, 120)));
        g.fill(new RoundRectangle2D.Double(-20, -12, 40, 24, 10, 10));
        g.setTransform(old);
        g.translate(x, y - z * 0.3);
        g.rotate(angle);
        g.scale(sc, sc);
        g.setColor(new Color(20, 20, 20));
        g.fill(new RoundRectangle2D.Double(-15, -12, 9, 4, 2, 2));
        g.fill(new RoundRectangle2D.Double(-15, 8, 9, 4, 2, 2));
        g.fill(new RoundRectangle2D.Double(7, -12, 9, 4, 2, 2));
        g.fill(new RoundRectangle2D.Double(7, 8, 9, 4, 2, 2));
        g.setColor(body);
        g.fill(new RoundRectangle2D.Double(-19, -10, 38, 20, 9, 9));
        g.setColor(stripe);
        g.fill(new Rectangle2D.Double(-19, -2.5, 38, 5));
        g.setColor(new Color(40, 60, 80));
        g.fill(new RoundRectangle2D.Double(3, -8, 7, 16, 4, 4));
        g.fill(new RoundRectangle2D.Double(-13, -7, 4, 14, 3, 3));
        g.setColor(Util.mix(body, Color.WHITE, 0.2));
        g.fill(new RoundRectangle2D.Double(-9, -8, 12, 16, 4, 4));
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(-7, -5, 10, 10));
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 8));
        g.drawString(number, -4, 3);
        g.setColor(new Color(30, 30, 30));
        g.fill(new Rectangle2D.Double(15, -8, 3, 16));
        g.setColor(new Color(255, 255, 220));
        for (int k = -1; k <= 2; k++) g.fill(new Ellipse2D.Double(15.5, k * 4 - 3.5, 3, 3));
        g.setColor(braking ? new Color(255, 40, 40) : new Color(140, 20, 20));
        g.fill(new Rectangle2D.Double(-19.5, -8, 2, 4));
        g.fill(new Rectangle2D.Double(-19.5, 4, 2, 4));
        if (braking) {
            g.setColor(new Color(255, 30, 30, 70));
            g.fill(new Ellipse2D.Double(-32, -12, 16, 24));
        }
        if (boosting) {
            g.setColor(new Color(130, 200, 255, 180));
            g.fill(new Ellipse2D.Double(-30, -3, 11, 6));
        }
        g.setTransform(old);
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        int ly = (int) (y - z * 0.3) - 22;
        g.setColor(Color.BLACK);
        g.drawString(label, (int) x - 8 + 1, ly + 1);
        g.setColor(new Color(240, 240, 255));
        g.drawString(label, (int) x - 8, ly);
        double hp = Util.clamp(health / 100.0, 0, 1);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect((int) x - 15, ly + 4, 30, 3);
        g.setColor(hp > 0.5 ? new Color(120, 220, 120) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 15, ly + 4, (int) (30 * hp), 3);
    }
}

class AIDriver {
    private final RallyCar c;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer;

    AIDriver(RallyCar c, Track track) { this.c = c; this.track = track; }

    InputState think(double dt, List<Obstacle> obstacles, RallyCar other) {
        InputState in = new InputState();
        if (c.airborne) { in.throttle = 1; return in; }
        int idx = track.nearestIndex(c.x, c.y);
        Point2D.Double target = track.centerline.get((idx + 16) % Track.N);
        stuckTimer = Math.abs(c.speed) < 25 && c.spinTimer <= 0 ? stuckTimer + dt : 0;
        if (stuckTimer > 0.8) { reverseTimer = 0.7; stuckTimer = 0; }
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            double back = Util.normAngle(Math.atan2(target.y - c.y, target.x - c.x) - c.angle);
            in.throttle = -1;
            in.steer = back > 0 ? -1 : 1;
            return in;
        }
        double diff = Util.normAngle(Math.atan2(target.y - c.y, target.x - c.x) - c.angle);
        for (Obstacle o : obstacles) {
            double dx = o.x - c.x, dy = o.y - c.y, d = Math.hypot(dx, dy);
            if (d < 85) {
                double a = Util.normAngle(Math.atan2(dy, dx) - c.angle);
                if (Math.abs(a) < 0.8) diff += a < 0 ? 0.5 : -0.5;
            }
        }
        if (other != null && other.alive && Math.hypot(other.x - c.x, other.y - c.y) < 50) {
            double a = Util.normAngle(Math.atan2(other.y - c.y, other.x - c.x) - c.angle);
            if (Math.abs(a) < 0.6) diff += a < 0 ? 0.3 : -0.3;
        }
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double curve = Math.abs(track.curvatureAhead(idx, 30));
        if (Math.abs(diff) > 1.2) in.throttle = 0.2;
        else if (curve > 0.9 && c.speed > 280) in.throttle = -1;
        else if (curve > 0.6 && c.speed > 330) in.throttle = 0;
        else in.throttle = 1;
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && curve < 0.3 && boostCooldown <= 0 && c.boostFuel > 35) {
            in.boost = true;
            if (Math.random() < 0.02) boostCooldown = 1.5;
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
    private volatile List<RallyCar> cars = new ArrayList<>();
    private final List<Obstacle> obstacles = new ArrayList<>();
    private final List<Crest> crests = new ArrayList<>();
    private final List<Corner> corners = new ArrayList<>();
    private final List<double[]> pines = new ArrayList<>();
    private volatile ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private double countdown, raceTime, time, finishGrace = -1;
    private final String[] lastNote = {"", ""};
    private final double[] noteFlash = {0, 0};
    private final BufferedImage staticLayer, overlay;
    private final double[] mistX = {0, 420, 860, 200, 700}, mistY = {200, 360, 520, 620, 140}, mistSp = {7, 11, 5, 9, 13};
    private final double[] birdX = {-60, -100, -130, -90}, birdY = {300, 290, 312, 320};
    private final double[] emberX = new double[24], emberY = new double[24], emberL = new double[24];
    private final double fireX = 900, fireY = 620;

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        track = new Track(buildRaw(), 92);
        buildCorners();
        int[] crestIdx = {Track.N * 8 / 100, Track.N * 45 / 100, Track.N * 77 / 100};
        for (int ci : crestIdx) crests.add(new Crest(track, bestStraight(ci)));
        Random r = new Random(77);
        for (Corner c : corners) {
            int mid = (c.start + c.end) / 2;
            double side = -c.dir;
            for (int k = -1; k <= 1; k++) {
                Point2D.Double p = track.pointAtOffset(mid + k * 10, side * (track.halfWidth + 14));
                obstacles.add(new Obstacle(p.x, p.y, 11, false));
            }
        }
        for (int i = 0; i < 9; i++) {
            int idx = r.nextInt(Track.N);
            double side = r.nextBoolean() ? 1 : -1;
            Point2D.Double p = track.pointAtOffset(idx, side * (track.halfWidth + 26 + r.nextDouble() * 20));
            obstacles.add(new Obstacle(p.x, p.y, 13 + r.nextDouble() * 6, true));
        }
        for (int i = 0; i < 520 && pines.size() < 190; i++) {
            double x = r.nextDouble() * W, y = r.nextDouble() * H;
            double d = Math.abs(track.lateral(x, y, track.nearestIndex(x, y)));
            if (d < track.halfWidth + 40 || Math.hypot(x - 640, (y - 435) * 1.62) < 195 || Math.hypot(x - 900, y - 680) < 60) continue;
            pines.add(new double[]{x, y, 14 + r.nextDouble() * 16, r.nextDouble() * 6});
        }
        pines.sort((a, b) -> Double.compare(a[1], b[1]));
        for (int i = 0; i < emberX.length; i++) emberL[i] = -1;
        staticLayer = renderStatic();
        overlay = renderOverlay();
    }

    private List<Point2D.Double> buildRaw() {
        double[][] v = {{40, 625}, {1240, 600}, {640, 110}};
        double[] rad = {110, 120, 150}, wig = {38, 0, -26};
        int n = v.length;
        double[][] t1 = new double[n][], t2 = new double[n][], cen = new double[n][];
        for (int i = 0; i < n; i++) {
            double[] p = v[i], a = v[(i + n - 1) % n], b = v[(i + 1) % n];
            double d1x = a[0] - p[0], d1y = a[1] - p[1], l1 = Math.hypot(d1x, d1y);
            double d2x = b[0] - p[0], d2y = b[1] - p[1], l2 = Math.hypot(d2x, d2y);
            d1x /= l1; d1y /= l1; d2x /= l2; d2y /= l2;
            double half = Math.acos(Util.clamp(d1x * d2x + d1y * d2y, -1, 1)) / 2;
            double td = rad[i] / Math.tan(half);
            double bx = d1x + d2x, by = d1y + d2y, bl = Math.hypot(bx, by);
            double cd = rad[i] / Math.sin(half);
            t1[i] = new double[]{p[0] + d1x * td, p[1] + d1y * td};
            t2[i] = new double[]{p[0] + d2x * td, p[1] + d2y * td};
            cen[i] = new double[]{p[0] + bx / bl * cd, p[1] + by / bl * cd};
        }
        List<Point2D.Double> pts = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            double a1 = Math.atan2(t1[i][1] - cen[i][1], t1[i][0] - cen[i][0]);
            double a2 = Math.atan2(t2[i][1] - cen[i][1], t2[i][0] - cen[i][0]);
            double d = Util.normAngle(a2 - a1);
            int steps = (int) Math.max(8, Math.abs(d) * rad[i]);
            for (int k = 0; k < steps; k++) {
                double a = a1 + d * k / steps;
                pts.add(new Point2D.Double(cen[i][0] + rad[i] * Math.cos(a), cen[i][1] + rad[i] * Math.sin(a)));
            }
            double[] A = t2[i], B = t1[(i + 1) % n];
            double L = Math.hypot(B[0] - A[0], B[1] - A[1]);
            double nx = -(B[1] - A[1]) / L, ny = (B[0] - A[0]) / L;
            int steps2 = (int) Math.max(4, L);
            for (int k = 0; k < steps2; k++) {
                double s = k / (double) steps2;
                double w = wig[i] * Math.sin(Util.TWO_PI * s) * Math.pow(Math.sin(Math.PI * s), 2);
                pts.add(new Point2D.Double(A[0] + (B[0] - A[0]) * s + nx * w, A[1] + (B[1] - A[1]) * s + ny * w));
            }
        }
        int startAt = 0;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < pts.size(); i++) {
            double d = pts.get(i).distance(330, 640);
            if (d < best) { best = d; startAt = i; }
        }
        List<Point2D.Double> rot = new ArrayList<>();
        for (int i = 0; i < pts.size(); i++) rot.add(pts.get((i + startAt) % pts.size()));
        return rot;
    }

    private int bestStraight(int around) {
        int best = around;
        double bc = Double.MAX_VALUE;
        for (int k = -40; k <= 40; k++) {
            int i = ((around + k) % Track.N + Track.N) % Track.N;
            double c = Math.abs(track.curvatureAhead(i - 10, 20));
            if (c < bc) { bc = c; best = i; }
        }
        return best;
    }

    private void buildCorners() {
        int n = Track.N;
        double ds = track.totalLength / n;
        double[] k = new double[n];
        for (int i = 0; i < n; i++) k[i] = Util.normAngle(track.tangentAngle(i + 3) - track.tangentAngle(i - 3)) / (6 * ds);
        double thr = 1.0 / 330;
        int startScan = 0;
        while (Math.abs(k[startScan]) > thr && startScan < n - 1) startScan++;
        int i = 0;
        while (i < n) {
            int idx = (startScan + i) % n;
            if (Math.abs(k[idx]) > thr) {
                int dir = k[idx] > 0 ? 1 : -1;
                int j = i;
                double maxK = 0;
                while (j < n && Math.abs(k[(startScan + j) % n]) > thr && (k[(startScan + j) % n] > 0 ? 1 : -1) == dir) {
                    maxK = Math.max(maxK, Math.abs(k[(startScan + j) % n]));
                    j++;
                }
                double r = 1 / maxK;
                int sev = r < 70 ? 1 : r < 100 ? 2 : r < 125 ? 3 : r < 160 ? 4 : r < 230 ? 5 : 6;
                boolean lg = (j - i) * ds > 280;
                if ((j - i) * ds > 40) corners.add(new Corner(idx, (startScan + j) % n, dir, sev, lg));
                i = j;
            } else {
                i++;
            }
        }
    }

    private String paceNote(RallyCar c) {
        if (corners.isEmpty()) return "";
        int idx = track.nearestIndex(c.x, c.y);
        Corner next = null;
        int bestAhead = Integer.MAX_VALUE;
        for (Corner cr : corners) {
            int ahead = ((cr.start - idx) % Track.N + Track.N) % Track.N;
            if (ahead > 2 && ahead < bestAhead) { bestAhead = ahead; next = cr; }
        }
        if (next == null) return "";
        boolean crest = false;
        for (Crest cs : crests) {
            int ca = ((cs.idx - idx) % Track.N + Track.N) % Track.N;
            if (ca < bestAhead) crest = true;
        }
        int dist = (int) (Math.round(bestAhead * track.totalLength / Track.N / 10.0) * 10);
        String call = next.call() + (crest ? " over crest" : "");
        return dist > 30 ? dist + " " + call : call;
    }

    private BufferedImage renderStatic() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(34, 48, 40), W, H, new Color(22, 34, 30)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(7);
        for (int i = 0; i < 5000; i++) {
            int c = r.nextInt(20);
            g.setColor(new Color(40 + c, 62 + c, 40 + c / 2, 120));
            g.fillOval(r.nextInt(W), r.nextInt(H), 3, 2);
        }
        for (int i = 0; i < 220; i++) {
            g.setColor(r.nextBoolean() ? new Color(190, 30, 50) : new Color(120, 130, 200));
            g.fillOval(r.nextInt(W), r.nextInt(H), 2, 2);
        }
        g.setPaint(new RadialGradientPaint(new Point2D.Double(640, 430), 160, new float[]{0f, 0.8f, 1f},
                new Color[]{new Color(70, 80, 130), new Color(110, 90, 120), new Color(60, 70, 60)}));
        g.fill(new Ellipse2D.Double(470, 330, 340, 210));
        g.setColor(new Color(240, 150, 120, 70));
        g.fill(new Ellipse2D.Double(560, 380, 160, 40));
        g.setColor(new Color(80, 70, 60));
        g.setStroke(new BasicStroke(3));
        g.draw(new Ellipse2D.Double(470, 330, 340, 210));
        g.setStroke(new BasicStroke((float) (track.halfWidth * 2 + 14), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(60, 56, 44));
        g.draw(track.mid);
        g.setColor(new Color(126, 112, 92));
        g.fill(track.road);
        for (int i = 0; i < 6000; i++) {
            int x = r.nextInt(W), y = r.nextInt(H);
            if (!track.road.contains(x, y)) continue;
            int c = r.nextInt(40);
            g.setColor(new Color(130 + c, 118 + c, 98 + c, 150));
            g.fillOval(x, y, 2, 2);
        }
        g.setStroke(new BasicStroke(9, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(100, 88, 72, 140));
        for (int lane = -1; lane <= 1; lane += 2) {
            Path2D.Double p = new Path2D.Double();
            for (int i = 0; i <= Track.N; i++) {
                Point2D.Double q = track.pointAtOffset(i, lane * 16);
                if (i == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
            }
            g.draw(p);
        }
        for (Crest c : crests) c.draw(g);
        Point2D.Double a = track.pointAtOffset(0, track.halfWidth + 8), b = track.pointAtOffset(0, -track.halfWidth - 8);
        g.setStroke(new BasicStroke(6));
        g.setColor(new Color(230, 230, 230));
        g.draw(new Line2D.Double(a, b));
        g.setColor(new Color(30, 60, 160));
        g.setStroke(new BasicStroke(6, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{8, 8}, 0));
        g.draw(new Line2D.Double(a, b));
        g.setStroke(new BasicStroke(1));
        g.dispose();
        return img;
    }

    private BufferedImage renderOverlay() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(255, 120, 60, 55), W, H, new Color(60, 40, 140, 70)));
        g.fillRect(0, 0, W, H);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), W * 0.72f, new float[]{0.45f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(10, 0, 30, 170)}));
        g.fillRect(0, 0, W, H);
        g.dispose();
        return img;
    }

    void start() {
        thread = new Thread(this, "rally-loop");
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
            try { if (sleep > 0) Thread.sleep(sleep); } catch (InterruptedException e) { return; }
        }
    }

    private void setupRace(boolean vsComputer) {
        vsAI = vsComputer;
        ParticleSystem ps = new ParticleSystem();
        double ang = track.tangentAngle(2);
        Point2D.Double p1 = track.pointAtOffset(2, -20), p2 = track.pointAtOffset(2, 20);
        RallyCar a = new RallyCar(p1.x, p1.y, ang, new Color(240, 240, 245), new Color(30, 80, 200), "P1", "1", ps);
        RallyCar b = new RallyCar(p2.x, p2.y, ang, new Color(230, 60, 40), new Color(250, 210, 40), vsComputer ? "CPU" : "P2", "2", ps);
        a.lastArcLen = track.cumulativeLength[track.nearestIndex(a.x, a.y)];
        b.lastArcLen = track.cumulativeLength[track.nearestIndex(b.x, b.y)];
        List<RallyCar> list = new ArrayList<>();
        list.add(a);
        list.add(b);
        ai = vsComputer ? new AIDriver(b, track) : null;
        particles = ps;
        cars = list;
        countdown = 3.999;
        raceTime = 0;
        finishGrace = -1;
        state = State.COUNTDOWN;
    }

    private void update(double dt) {
        time += dt;
        int pm = pendingMode;
        if (pm != 0) { pendingMode = 0; setupRace(pm == 2); }
        for (int i = 0; i < mistX.length; i++) { mistX[i] += mistSp[i] * dt; if (mistX[i] > W + 200) mistX[i] = -560; }
        for (int i = 0; i < birdX.length; i++) { birdX[i] += 55 * dt; birdY[i] -= 6 * dt; if (birdX[i] > W + 60) { birdX[i] = -60 - i * 30; birdY[i] = 300 + i * 10; } }
        for (int i = 0; i < emberX.length; i++) {
            emberL[i] -= dt;
            if (emberL[i] < 0) { emberX[i] = fireX + (Math.random() - 0.5) * 10; emberY[i] = fireY; emberL[i] = 0.8 + Math.random() * 1.4; }
            emberX[i] += Math.sin(time * 3 + i) * 12 * dt;
            emberY[i] -= 30 * dt;
        }
        for (int i = 0; i < 2; i++) noteFlash[i] = Math.max(0, noteFlash[i] - dt);
        List<RallyCar> cs = cars;
        if (state == State.COUNTDOWN) {
            countdown -= dt;
            if (countdown <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt, cs);
        }
        if (cs.size() == 2) {
            for (int i = 0; i < 2; i++) {
                String n = paceNote(cs.get(i));
                String core = n.replaceAll("^[0-9]+ ", "");
                String prev = lastNote[i].replaceAll("^[0-9]+ ", "");
                if (!core.equals(prev)) noteFlash[i] = 0.6;
                lastNote[i] = n;
            }
        }
        particles.update(dt);
    }

    private InputState readInput(int up, int down, int left, int right, int boost) {
        InputState in = new InputState();
        in.throttle = keys.contains(up) ? 1 : keys.contains(down) ? -1 : 0;
        in.steer = keys.contains(left) ? -1 : keys.contains(right) ? 1 : 0;
        in.boost = keys.contains(boost);
        return in;
    }

    private void updateRace(double dt, List<RallyCar> cs) {
        raceTime += dt;
        RallyCar a = cs.get(0), b = cs.get(1);
        InputState in1 = readInput(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = vsAI && ai != null ? ai.think(dt, obstacles, a)
                : readInput(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        if (a.finished) in1 = new InputState();
        if (b.finished) in2 = new InputState();
        a.update(dt, in1, track, crests);
        b.update(dt, in2, track, crests);
        collide(a, b);
        for (Obstacle o : obstacles) { hit(a, o); hit(b, o); }
        Point2D.Double sp = track.centerline.get(0);
        for (RallyCar c : cs) {
            if (c.justLapped && !c.finished) {
                particles.burst(sp.x, sp.y, 36, 180, 1.0, 4, new Color(140, 200, 255), Particle.Kind.SPARK, 0);
                particles.addText(sp.x, sp.y - 40, c.label + (c.lap >= TOTAL_LAPS ? " FINISH!" : " SPLIT " + (c.lap + 1)), new Color(220, 235, 255));
            }
            if (!c.finished && c.lap >= TOTAL_LAPS) {
                c.finished = true;
                c.finishTime = raceTime;
                if (finishGrace < 0) finishGrace = 15;
            }
        }
        if (finishGrace > 0) {
            finishGrace -= dt;
            if (finishGrace <= 0) state = State.FINISHED;
        }
        if (a.finished && b.finished) state = State.FINISHED;
    }

    private void collide(RallyCar a, RallyCar b) {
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
            if (rel > 150) { a.spinOut(0.4); b.spinOut(0.4); }
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 10, 150, 0.3, 3, new Color(255, 220, 150), Particle.Kind.SPARK, 0);
        }
    }

    private void hit(RallyCar c, Obstacle o) {
        if (!c.alive || c.z > 6) return;
        double dx = c.x - o.x, dy = c.y - o.y, d = Math.hypot(dx, dy), min = c.radius() + o.radius;
        if (d < min && d > 1e-4) {
            c.x += dx / d * (min - d);
            c.y += dy / d * (min - d);
            double impact = Math.abs(c.speed);
            c.damage(impact * (o.rock ? 0.045 : 0.02));
            c.speed *= o.rock ? -0.3 : 0.5;
            if (o.rock && impact > 120) c.spinOut(0.45);
            particles.burst(o.x, o.y, 10, 110, 0.5, 4, o.rock ? new Color(150, 150, 150) : new Color(240, 230, 200), Particle.Kind.DEBRIS, 0);
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.drawImage(staticLayer, 0, 0, null);
        drawLake(g);
        drawCampfire(g);
        for (Obstacle o : obstacles) o.draw(g);
        for (Crest c : crests) c.drawSigns(g, time);
        ParticleSystem ps = particles;
        List<RallyCar> cs = cars;
        for (RallyCar c : cs) c.drawBeams(g);
        for (RallyCar c : cs) if (!c.airborne) c.draw(g);
        ps.draw(g);
        for (RallyCar c : cs) if (c.airborne) c.draw(g);
        drawPines(g);
        drawMist(g);
        g.drawImage(overlay, 0, 0, null);
        drawBirds(g);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, cs); drawCountdown(g); break;
            case RACING: drawHud(g, cs); break;
            case FINISHED: drawHud(g, cs); drawFinish(g, cs); break;
        }
    }

    private void drawLake(Graphics2D g) {
        g.setColor(new Color(255, 190, 150, 60));
        for (int i = 0; i < 6; i++) {
            double w = 40 + 25 * Math.sin(time * 1.2 + i * 0.9);
            g.fill(new Rectangle2D.Double(640 - w / 2 + Math.sin(time * 0.7 + i) * 12, 400 + i * 14, w, 2));
        }
        g.setColor(new Color(220, 220, 255, 40));
        double rip = (time * 20) % 60;
        g.draw(new Ellipse2D.Double(700 - rip, 470 - rip * 0.4, rip * 2, rip * 0.8));
    }

    private void drawCampfire(Graphics2D g) {
        double fx = fireX, fy = fireY + 60;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(fx, fy), 60, new float[]{0f, 1f},
                new Color[]{new Color(255, 160, 60, (int) (90 + 30 * Math.sin(time * 9))), new Color(255, 120, 40, 0)}));
        g.fill(new Ellipse2D.Double(fx - 60, fy - 60, 120, 120));
        g.setColor(new Color(80, 50, 30));
        g.fill(new Rectangle2D.Double(fx - 10, fy - 2, 20, 4));
        for (int k = 0; k < 3; k++) {
            double fl = 6 + 4 * Math.sin(time * 12 + k * 2);
            g.setColor(k == 0 ? new Color(255, 90, 30) : k == 1 ? new Color(255, 170, 40) : new Color(255, 240, 150));
            g.fill(new Ellipse2D.Double(fx - fl / 2 + (k - 1) * 3, fy - fl, fl, fl));
        }
        for (int i = 0; i < emberX.length; i++) {
            if (emberL[i] <= 0) continue;
            g.setColor(new Color(255, 180, 80, (int) Util.clamp(emberL[i] * 150, 0, 255)));
            g.fill(new Ellipse2D.Double(emberX[i], emberY[i] + 60, 2.5, 2.5));
        }
        for (int s = 0; s < 6; s++) {
            double ang = s * Util.TWO_PI / 6;
            double px = fx + Math.cos(ang) * 30, py = fy + Math.sin(ang) * 22;
            double cheer = Math.abs(Math.sin(time * 4 + s)) * 2;
            g.setColor(Color.getHSBColor(s / 6f, 0.5f, 0.7f));
            g.fill(new Ellipse2D.Double(px - 6, py - 6 - cheer, 12, 12));
            g.setColor(new Color(240, 200, 170));
            g.fill(new Ellipse2D.Double(px - 3.5, py - 3.5 - cheer, 7, 7));
        }
        if (Math.sin(time * 2.3) > 0.985) {
            g.setColor(new Color(255, 255, 255, 200));
            g.fill(new Ellipse2D.Double(fx + 24, fy - 30, 10, 10));
        }
    }

    private void drawPines(Graphics2D g) {
        for (double[] p : pines) {
            double x = p[0], y = p[1], s = p[2];
            double sway = Math.sin(time * 0.9 + p[3]) * 1.5;
            g.setColor(new Color(0, 0, 0, 70));
            g.fill(new Ellipse2D.Double(x - s + 6, y - s * 0.6 + 8, s * 2.2, s * 1.4));
            for (int layer = 0; layer < 3; layer++) {
                double rr = s * (1 - layer * 0.28);
                Color c = layer == 0 ? new Color(18, 44, 30) : layer == 1 ? new Color(28, 62, 40) : new Color(46, 84, 52);
                g.setColor(c);
                Path2D.Double star = new Path2D.Double();
                int pts = 9;
                for (int k = 0; k < pts * 2; k++) {
                    double a = Math.PI * k / pts + layer * 0.3;
                    double rad = (k % 2 == 0 ? rr : rr * 0.62);
                    double px = x + sway * (layer + 1) * 0.5 + Math.cos(a) * rad, py = y + Math.sin(a) * rad;
                    if (k == 0) star.moveTo(px, py); else star.lineTo(px, py);
                }
                star.closePath();
                g.fill(star);
            }
            g.setColor(new Color(255, 170, 120, 40));
            g.fill(new Ellipse2D.Double(x - s * 0.5 + sway, y - s * 0.6, s * 0.6, s * 0.4));
        }
    }

    private void drawMist(Graphics2D g) {
        for (int i = 0; i < mistX.length; i++) {
            int a = (int) (40 + 18 * Math.sin(time * 0.5 + i));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(mistX[i] + 250, mistY[i]), 280, new float[]{0f, 1f},
                    new Color[]{new Color(210, 200, 230, a), new Color(210, 200, 230, 0)}));
            g.fill(new Ellipse2D.Double(mistX[i] - 30, mistY[i] - 90, 560, 180));
        }
    }

    private void drawBirds(Graphics2D g) {
        g.setColor(new Color(20, 10, 30, 200));
        g.setStroke(new BasicStroke(1.8f));
        for (int i = 0; i < birdX.length; i++) {
            double f = Math.sin(time * 8 + i) * 5;
            g.draw(new Line2D.Double(birdX[i] - 7, birdY[i] - f, birdX[i], birdY[i]));
            g.draw(new Line2D.Double(birdX[i], birdY[i], birdX[i] + 7, birdY[i] - f));
        }
        g.setStroke(new BasicStroke(1));
    }

    private void centerText(Graphics2D g, String s, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(0, 0, 0, 200));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(10, 5, 25, 160));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 72));
        shadowText(g, "FOREST RALLY FINLAND", 220, new Color(255, 190, 120));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "EXTREME SPORTS RACING #7  -  Nordic Pine Forest at Dusk", 262, new Color(220, 220, 255));
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        shadowText(g, "[1]  Two Players          [2]  vs Computer", 350, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D  +  SPACE boost        P2: Arrow keys  +  ENTER boost", 400, new Color(220, 220, 240));
        shadowText(g, "Listen to your co-driver: pace notes call the next corner (1 = hairpin, 6 = flat).", 450, new Color(255, 220, 160));
        shadowText(g, "Yellow arrow boards mark crests - hit them fast and the car takes flight.", 476, new Color(255, 220, 160));
        shadowText(g, "3 laps  |  ESC quits", 530, new Color(210, 200, 230));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 110));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        shadowText(g, txt, H / 2 + 30, new Color(255, 200, 120));
    }

    private void drawHud(Graphics2D g, List<RallyCar> cs) {
        if (cs.size() < 2) return;
        RallyCar a = cs.get(0), b = cs.get(1);
        panel(g, a, 14);
        panel(g, b, W - 234);
        g.setColor(new Color(10, 5, 25, 180));
        g.fillRoundRect(W / 2 - 150, 8, 300, 40, 14, 14);
        g.setFont(new Font("Monospaced", Font.BOLD, 18));
        g.setColor(new Color(230, 230, 255));
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? a.label : b.label;
        centerText(g, String.format("STAGE %6.1fs   LEAD %s", raceTime, lead), 34);
        coDriver(g, 0, 14, a);
        if (!vsAI) coDriver(g, 1, W - 344, b);
    }

    private void coDriver(Graphics2D g, int i, int x, RallyCar c) {
        int y = H - 74;
        g.setColor(new Color(10, 5, 25, 190));
        g.fillRoundRect(x, y, 330, 60, 14, 14);
        g.setColor(noteFlash[i] > 0 ? new Color(255, 210, 90) : new Color(120, 110, 160));
        g.setStroke(new BasicStroke(2));
        g.drawRoundRect(x, y, 330, 60, 14, 14);
        g.setStroke(new BasicStroke(1));
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.setColor(new Color(190, 180, 220));
        g.drawString("CO-DRIVER  " + c.label, x + 12, y + 16);
        for (int k = 0; k < 8; k++) {
            double h = noteFlash[i] > 0 ? 4 + Math.abs(Math.sin(time * 20 + k * 1.3)) * 12 : 2;
            g.setColor(new Color(255, 200, 100));
            g.fillRect(x + 290 + k * 4, (int) (y + 30 - h / 2), 2, (int) h);
        }
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 22));
        g.setColor(noteFlash[i] > 0 ? new Color(255, 230, 140) : Color.WHITE);
        g.drawString("\"" + lastNote[i] + "\"", x + 12, y + 46);
    }

    private void panel(Graphics2D g, RallyCar c, int x) {
        g.setColor(new Color(10, 5, 25, 185));
        g.fillRoundRect(x, 8, 220, 80, 14, 14);
        g.setColor(c.stripe);
        g.fillRoundRect(x, 8, 8, 80, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(c.label + "  LAP " + Math.min(c.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (c.finished ? "  DONE" : ""), x + 16, 28);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, 45);
        g.drawString("BST", x + 16, 61);
        bar(g, x + 44, 37, 166, 9, c.health / 100.0, c.health > 50 ? new Color(120, 220, 120) : c.health > 25 ? Color.ORANGE : Color.RED);
        bar(g, x + 44, 53, 166, 9, c.boostFuel / 100.0, new Color(120, 190, 255));
        g.setColor(c.airborne ? new Color(255, 220, 120) : new Color(200, 200, 230));
        g.drawString(c.airborne ? "AIRBORNE!" : String.format("%3d km/h   jumps %d", (int) (Math.abs(c.speed) * 0.45), c.jumps), x + 16, 80);
    }

    private void bar(Graphics2D g, int x, int y, int w, int h, double f, Color c) {
        g.setColor(new Color(0, 0, 0, 200));
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(c);
        g.fillRoundRect(x, y, (int) (w * Util.clamp(f, 0, 1)), h, 6, 6);
    }

    private void drawFinish(Graphics2D g, List<RallyCar> cs) {
        g.setColor(new Color(10, 5, 25, 175));
        g.fillRect(0, 0, W, H);
        RallyCar a = cs.get(0), b = cs.get(1);
        RallyCar win = (a.finished && b.finished) ? (a.finishTime <= b.finishTime ? a : b) : (a.finished ? a : b);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 60));
        shadowText(g, "STAGE COMPLETE", H / 2 - 80, new Color(255, 190, 120));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, "FASTEST: " + win.label + String.format("  (%.1fs)", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, "R = rematch     M = menu", H / 2 + 40, new Color(220, 220, 240));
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
