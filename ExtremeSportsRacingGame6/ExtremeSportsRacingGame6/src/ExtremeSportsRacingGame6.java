import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame6 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("ATV Swamp Rally - Extreme Sports Racing #6");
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

class MudPit {
    final double x, y, rx, ry;
    final Path2D.Double shape = new Path2D.Double();
    final double[] bubbleX = new double[5], bubbleY = new double[5], bubblePhase = new double[5];

    MudPit(double x, double y, double rx, double ry, long seed) {
        this.x = x; this.y = y; this.rx = rx; this.ry = ry;
        Random r = new Random(seed);
        int n = 18;
        for (int i = 0; i < n; i++) {
            double a = Util.TWO_PI * i / n, k = 0.82 + r.nextDouble() * 0.3;
            double px = x + Math.cos(a) * rx * k, py = y + Math.sin(a) * ry * k;
            if (i == 0) shape.moveTo(px, py); else shape.lineTo(px, py);
        }
        shape.closePath();
        for (int i = 0; i < 5; i++) {
            double a = r.nextDouble() * Util.TWO_PI, d = r.nextDouble() * 0.6;
            bubbleX[i] = x + Math.cos(a) * rx * d;
            bubbleY[i] = y + Math.sin(a) * ry * d;
            bubblePhase[i] = r.nextDouble() * 3;
        }
    }

    boolean contains(double px, double py) {
        double dx = (px - x) / rx, dy = (py - y) / ry;
        return dx * dx + dy * dy < 0.85;
    }

    void draw(Graphics2D g, double t) {
        g.setColor(new Color(58, 40, 22));
        g.fill(shape);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(x, y), (float) Math.max(rx, ry), new float[]{0f, 1f},
                new Color[]{new Color(92, 66, 36), new Color(58, 40, 22, 0)}));
        g.fill(shape);
        g.setColor(new Color(140, 110, 70, 90));
        g.setStroke(new BasicStroke(2));
        double sw = Math.sin(t * 1.3) * 3;
        g.draw(new Ellipse2D.Double(x - rx * 0.5 + sw, y - ry * 0.25, rx * 0.7, ry * 0.3));
        g.setStroke(new BasicStroke(1));
        for (int i = 0; i < 5; i++) {
            double ph = (t * 0.7 + bubblePhase[i]) % 2.0;
            double r = 2 + ph * 4;
            g.setColor(new Color(160, 130, 90, (int) (180 * (1 - ph / 2))));
            g.draw(new Ellipse2D.Double(bubbleX[i] - r, bubbleY[i] - r * 0.7, r * 2, r * 1.4));
        }
    }
}

class Gator {
    final int idx;
    final double amp, rate;
    double phase, x, y, heading, offset, jaw;
    final double len = 64, rad = 11;
    private final double bx, by, nx, ny;

    Gator(Track track, int idx, double amp, double rate, double phase) {
        this.idx = idx; this.amp = amp; this.rate = rate; this.phase = phase;
        Point2D.Double c = track.centerline.get(idx), n = track.normals.get(idx);
        bx = c.x; by = c.y; nx = n.x; ny = n.y;
        update(0, null);
    }

    void update(double dt, List<Quad> quads) {
        phase += rate * dt;
        offset = amp * Math.sin(phase);
        double dir = Math.cos(phase) >= 0 ? 1 : -1;
        x = bx + nx * offset;
        y = by + ny * offset;
        heading = Math.atan2(ny * dir, nx * dir);
        double target = 0;
        if (quads != null) for (Quad q : quads) if (q.alive && Math.hypot(q.x - headX(), q.y - headY()) < 80) target = 1;
        jaw += (target - jaw) * Math.min(1, dt * 6);
    }

    double headX() { return x + Math.cos(heading) * len / 2; }
    double headY() { return y + Math.sin(heading) * len / 2; }

    double distTo(double px, double py) {
        double ax = x - Math.cos(heading) * len / 2, ay = y - Math.sin(heading) * len / 2;
        double ex = headX() - ax, ey = headY() - ay;
        double t = Util.clamp(((px - ax) * ex + (py - ay) * ey) / (ex * ex + ey * ey), 0, 1);
        return Math.hypot(px - (ax + ex * t), py - (ay + ey * t));
    }

    void draw(Graphics2D g, double t, double halfWidth) {
        boolean inWater = Math.abs(offset) > halfWidth + 6;
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(heading);
        if (inWater) {
            g.setColor(new Color(170, 210, 200, 70));
            g.setStroke(new BasicStroke(1.5f));
            for (int k = 0; k < 3; k++) {
                double w = (t * 30 + k * 14) % 42;
                g.draw(new Line2D.Double(-len / 2 - w, -8 - w * 0.5, len / 2 - 10, -4));
                g.draw(new Line2D.Double(-len / 2 - w, 8 + w * 0.5, len / 2 - 10, 4));
            }
        }
        Composite oc = g.getComposite();
        if (inWater) g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.7f));
        double tail = Math.sin(t * 3 + phase) * 6;
        Path2D.Double body = new Path2D.Double();
        body.moveTo(-len / 2 - 16, tail);
        body.quadTo(-len / 2, -9, -len / 4, -rad);
        body.lineTo(len / 4, -rad + 1);
        body.quadTo(len / 2, -7, len / 2, 0);
        body.quadTo(len / 2, 7, len / 4, rad - 1);
        body.lineTo(-len / 4, rad);
        body.quadTo(-len / 2, 9, -len / 2 - 16, tail);
        g.setColor(new Color(64, 74, 40));
        g.fill(body);
        g.setColor(new Color(40, 48, 26));
        for (double sx = -len / 2 + 6; sx < len / 4; sx += 7) {
            g.fill(new Ellipse2D.Double(sx, -5, 5, 3));
            g.fill(new Ellipse2D.Double(sx + 3, 2, 5, 3));
        }

        g.setColor(new Color(54, 62, 34));
        for (int s = -1; s <= 1; s += 2) {
            g.fill(new Ellipse2D.Double(len / 6, s * rad - 3, 9, 6));
            g.fill(new Ellipse2D.Double(-len / 5, s * rad - 3, 9, 6));
        }

        double open = jaw * 0.5;
        g.setColor(new Color(70, 82, 44));
        AffineTransform h = g.getTransform();
        g.translate(len / 2 - 4, 0);
        g.rotate(-open);
        g.fill(new RoundRectangle2D.Double(0, -6, 24, 7, 6, 6));
        g.setTransform(h);
        g.translate(len / 2 - 4, 0);
        g.rotate(open);
        g.fill(new RoundRectangle2D.Double(0, -1, 24, 7, 6, 6));
        if (jaw > 0.2) {
            g.setColor(new Color(220, 120, 110));
            g.fill(new Ellipse2D.Double(2, -2, 16, 4));
            g.setColor(Color.WHITE);
            for (int k = 0; k < 4; k++) g.fill(new Rectangle2D.Double(4 + k * 5, -1.5, 1.5, 3));
        }
        g.setTransform(h);

        g.setColor(new Color(240, 220, 80));
        g.fill(new Ellipse2D.Double(len / 2 - 8, -8, 5, 4));
        g.fill(new Ellipse2D.Double(len / 2 - 8, 4, 5, 4));
        g.setColor(Color.BLACK);
        g.fill(new Rectangle2D.Double(len / 2 - 6.5, -7.5, 1.2, 3));
        g.fill(new Rectangle2D.Double(len / 2 - 6.5, 4.5, 1.2, 3));
        g.setComposite(oc);
        g.setStroke(new BasicStroke(1));
        g.setTransform(old);
    }
}

class Quad {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, inMud, inWater;
    double respawnTimer, spinTimer, muddy, bounce;
    int lap;
    double lastArcLen, unwrappedDistance;
    boolean finished, justLapped;
    double finishTime = -1;

    final Color body, accent;
    final String label;
    final ParticleSystem ps;

    static final double MAX_SPEED = 360, MAX_REVERSE = -140, ACCEL = 300, BRAKE = 560, FRICTION = 130;
    static final double TURN_RATE = 3.0, GRIP = 7.0, BOOST_MULT = 1.5, RADIUS = 16;

    private double fxTimer;

    Quad(double x, double y, double angle, Color body, Color accent, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle; this.body = body; this.accent = accent; this.label = label; this.ps = ps;
    }

    void update(double dt, InputState in, Track track, List<MudPit> pits) {
        justLapped = false;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        int idx = track.nearestIndex(x, y);
        inWater = Math.abs(track.lateral(x, y, idx)) > track.halfWidth + 4;
        inMud = false;
        for (MudPit p : pits) if (p.contains(x, y)) { inMud = true; break; }
        if (inMud) muddy = Math.min(1, muddy + dt * 0.8);
        else muddy = Math.max(0, muddy - dt * 0.05);

        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 6.5 * dt;
            speed *= Math.pow(0.3, dt);
            boosting = false;
        } else {
            applyControls(dt, in);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = Math.max(2.0, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 3.0);
        if (inMud) grip *= 0.45;
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        if (x < 12 || x > Util.W - 12) { x = Util.clamp(x, 12, Util.W - 12); speed *= 0.5; vx *= -0.3; }
        if (y < 12 || y > Util.H - 12) { y = Util.clamp(y, 12, Util.H - 12); speed *= 0.5; vy *= -0.3; }
        bounce += Math.abs(speed) * dt * 0.09;

        double s = track.cumulativeLength[track.nearestIndex(x, y)];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int nl = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (nl > lap) justLapped = true;
        lap = nl;

        if (boosting) boostFuel = Math.max(0, boostFuel - 34 * dt);
        else boostFuel = Math.min(100, boostFuel + 10 * dt);
        emitFx(dt);
    }

    private void applyControls(double dt, InputState in) {
        boosting = in.boost && boostFuel > 4 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1.0);
        if (inWater) top *= 0.45;
        if (inMud) top *= 0.42;
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1.0) * dt * (inMud ? 0.5 : 1);
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt;
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        if (speed > top) speed = Math.max(top, speed - (inMud ? 520 : 300) * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1) * (inMud ? 0.7 : 1);
    }

    private void emitFx(double dt) {
        fxTimer -= dt;
        double sp = Math.hypot(vx, vy);
        if (sp < 30 || fxTimer > 0) return;
        fxTimer = inMud || inWater ? 0.02 : 0.05;
        for (int side = -1; side <= 1; side += 2) {
            double rx = x - Math.cos(angle) * 13 + Math.cos(angle + Math.PI / 2) * side * 10;
            double ry = y - Math.sin(angle) * 13 + Math.sin(angle + Math.PI / 2) * side * 10;
            if (inMud) {

                double a = angle + Math.PI + (Math.random() - 0.5) * 1.4;
                double v = 120 + Math.random() * 160;
                Particle p = new Particle(rx, ry, Math.cos(a) * v, Math.sin(a) * v, 0.7 + Math.random() * 0.4,
                        4 + Math.random() * 5, -2, new Color(80 + (int) (Math.random() * 30), 55, 28), Particle.Kind.DEBRIS);
                p.drag = 0.93;
                ps.add(p);
            } else if (inWater) {
                ps.add(new Particle(rx, ry, -vx * 0.2 + (Math.random() - 0.5) * 80, -vy * 0.2 + (Math.random() - 0.5) * 80,
                        0.5, 4, 6, new Color(170, 220, 210, 170), Particle.Kind.DUST));
            } else if (side == 1) {
                ps.add(new Particle(rx, ry, -vx * 0.1 + (Math.random() - 0.5) * 20, -vy * 0.1 + (Math.random() - 0.5) * 20,
                        0.5, 5, 8, new Color(120, 100, 70, 110), Particle.Kind.DUST));
            }
        }
        if (boosting) ps.add(new Particle(x - Math.cos(angle) * 18, y - Math.sin(angle) * 18, -vx * 0.3, -vy * 0.3, 0.3, 4, 0,
                new Color(140, 255, 160), Particle.Kind.SPARK));
    }

    void damage(double amt) {
        if (!alive) return;
        health -= amt;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.2;
            ps.burst(x, y, 26, 170, 0.9, 7, new Color(90, 70, 50), Particle.Kind.DEBRIS, 0);
            ps.burst(x, y, 12, 120, 1.0, 12, new Color(60, 60, 60, 160), Particle.Kind.DUST, 0);
            ps.addText(x, y - 20, "ROLLED!", new Color(255, 140, 90));
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = 0; vx = 0; vy = 0; spinTimer = 0;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.tangentAngle(idx);
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    double radius() { return RADIUS; }

    void draw(Graphics2D g) {
        if (!alive) return;
        AffineTransform old = g.getTransform();

        g.translate(x, y);
        g.rotate(angle);
        g.setPaint(new GradientPaint(16, 0, new Color(255, 240, 170, 90), 120, 0, new Color(255, 240, 170, 0)));
        Path2D.Double cone = new Path2D.Double();
        cone.moveTo(16, -5);
        cone.lineTo(120, -40);
        cone.lineTo(120, 40);
        cone.lineTo(16, 5);
        cone.closePath();
        g.fill(cone);
        g.setColor(new Color(0, 0, 0, 80));
        g.fill(new RoundRectangle2D.Double(-18, -15, 40, 32, 10, 10));
        double b = Math.sin(bounce) * 0.8;

        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                g.setColor(new Color(22, 22, 20));
                g.fill(new RoundRectangle2D.Double(sx * 11 - 6, sy * 12 - 4.5, 12, 9, 4, 4));
                g.setColor(new Color(70, 66, 60));
                double off = (bounce * 2) % 3;
                for (double k = -5 + off; k < 5; k += 3) g.fill(new Rectangle2D.Double(sx * 11 + k, sy * 12 - 4.5, 1, 9));
            }
        }

        g.setColor(new Color(40, 40, 44));
        g.fill(new Rectangle2D.Double(-12, -3, 26, 6));
        g.setColor(Util.mix(body, new Color(90, 64, 34), muddy * 0.7));
        g.fill(new RoundRectangle2D.Double(-15 + b, -10, 32, 20, 10, 10));
        g.setColor(accent);
        g.fill(new RoundRectangle2D.Double(8 + b, -9, 9, 18, 6, 6));
        g.fill(new RoundRectangle2D.Double(-16 + b, -9, 7, 18, 4, 4));

        g.setColor(new Color(30, 30, 30));
        g.draw(new Rectangle2D.Double(-17 + b, -7, 6, 14));

        g.setColor(new Color(255, 250, 210));
        g.fill(new Ellipse2D.Double(15 + b, -7, 4, 4));
        g.fill(new Ellipse2D.Double(15 + b, 3, 4, 4));

        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(30, 30, 34));
        g.draw(new Line2D.Double(7 + b, -11, 7 + b, 11));
        g.setColor(new Color(50, 60, 50));
        g.fill(new Ellipse2D.Double(-9 + b, -8, 14, 16));
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(0 + b, -6, 7 + b, -10));
        g.draw(new Line2D.Double(0 + b, 6, 7 + b, 10));
        g.setColor(accent);
        g.fill(new Ellipse2D.Double(-5 + b, -5.5, 11, 11));
        g.setColor(new Color(20, 20, 26));
        g.fill(new Rectangle2D.Double(3 + b, -3.5, 3, 7));
        if (muddy > 0.1) {
            g.setColor(new Color(70, 48, 24, (int) (200 * muddy)));
            g.fill(new Ellipse2D.Double(-12, -8, 6, 5));
            g.fill(new Ellipse2D.Double(4, 4, 7, 5));
            g.fill(new Ellipse2D.Double(-3, -10, 5, 4));
        }
        g.setStroke(new BasicStroke(1));
        g.setTransform(old);

        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(Color.BLACK);
        g.drawString(label, (int) x - 8 + 1, (int) y - 23);
        g.setColor(new Color(230, 255, 210));
        g.drawString(label, (int) x - 8, (int) y - 24);
        double hp = Util.clamp(health / 100.0, 0, 1);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect((int) x - 15, (int) y - 20, 30, 3);
        g.setColor(hp > 0.5 ? new Color(140, 230, 110) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 15, (int) y - 20, (int) (30 * hp), 3);
    }
}

class AIDriver {
    private final Quad q;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer;

    AIDriver(Quad q, Track track) { this.q = q; this.track = track; }

    InputState think(double dt, List<Gator> gators, List<MudPit> pits, Quad other) {
        InputState in = new InputState();
        int idx = track.nearestIndex(q.x, q.y);
        Point2D.Double target = track.centerline.get((idx + 17) % Track.N);
        stuckTimer = Math.abs(q.speed) < 25 && q.spinTimer <= 0 ? stuckTimer + dt : 0;
        if (stuckTimer > 0.8) { reverseTimer = 0.7; stuckTimer = 0; }
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            double back = Util.normAngle(Math.atan2(target.y - q.y, target.x - q.x) - q.angle);
            in.throttle = -1;
            in.steer = back > 0 ? -1 : 1;
            return in;
        }
        double diff = Util.normAngle(Math.atan2(target.y - q.y, target.x - q.x) - q.angle);
        for (Gator gt : gators) {
            double dx = gt.x - q.x, dy = gt.y - q.y, d = Math.hypot(dx, dy);
            if (d < 120 && Math.abs(gt.offset) < track.halfWidth + 30) {
                double a = Util.normAngle(Math.atan2(dy, dx) - q.angle);
                if (Math.abs(a) < 1.0) diff += a < 0 ? 0.7 : -0.7;
            }
        }
        for (MudPit p : pits) {
            double dx = p.x - q.x, dy = p.y - q.y, d = Math.hypot(dx, dy);
            if (d < 110 && d > 20) {
                double a = Util.normAngle(Math.atan2(dy, dx) - q.angle);
                if (Math.abs(a) < 0.5) diff += a < 0 ? 0.25 : -0.25;
            }
        }
        if (other != null && other.alive && Math.hypot(other.x - q.x, other.y - q.y) < 50) {
            double a = Util.normAngle(Math.atan2(other.y - q.y, other.x - q.x) - q.angle);
            if (Math.abs(a) < 0.6) diff += a < 0 ? 0.3 : -0.3;
        }
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double curve = Math.abs(track.curvatureAhead(idx, 28));
        in.throttle = Math.abs(diff) > 1.2 ? 0.25 : (curve > 0.9 && q.speed > 270 ? 0 : 1);
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && curve < 0.45 && boostCooldown <= 0 && q.boostFuel > 35 && !q.inMud) {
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
    private volatile List<Quad> quads = new ArrayList<>();
    private final List<MudPit> pits = new ArrayList<>();
    private final List<Gator> gators = new ArrayList<>();
    private volatile ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private double countdown, raceTime, time, finishGrace = -1;
    private final BufferedImage staticLayer, overlay;

    private final double[] flyX = new double[70], flyY = new double[70], flyVX = new double[70], flyVY = new double[70], flyPh = new double[70];
    private final double[] mistX = {0, 300, 700, 1000, 150, 850}, mistY = {170, 300, 450, 600, 520, 240}, mistSp = {8, 12, 6, 15, 10, 9};
    private final double[][] cypress = {{60, 120, 1.1}, {170, 60, 0.8}, {1210, 110, 1.0}, {1100, 50, 0.8}, {40, 640, 1.1}, {1230, 650, 1.2},
            {460, 415, 0.9}, {820, 380, 1.0}, {640, 470, 0.7}, {300, 690, 0.8}, {980, 700, 0.9}, {640, 40, 0.8}};

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        List<Point2D.Double> raw = new ArrayList<>();
        int m = 2400;
        for (int i = 0; i < m; i++) {
            double t = Math.PI / 2 + Util.TWO_PI * i / m;
            double f = 1 + 0.12 * Math.sin(3 * t) + 0.03 * Math.sin(5 * t + 1);
            raw.add(new Point2D.Double(640 + 480 * f * Math.cos(t), 415 + 235 * f * Math.sin(t)));
        }
        track = new Track(raw, 96);
        int[] pitIdx = {70, 190, 300, 420, 540};
        Random r = new Random(66);
        for (int i = 0; i < pitIdx.length; i++) {
            Point2D.Double p = track.pointAtOffset(pitIdx[i], (r.nextDouble() - 0.5) * 30);
            pits.add(new MudPit(p.x, p.y, 40 + r.nextInt(14), 34 + r.nextInt(10), 100 + i));
        }
        int[] gatorIdx = {130, 360, 480, 600};
        for (int i = 0; i < gatorIdx.length; i++)
            gators.add(new Gator(track, gatorIdx[i], track.halfWidth + 70, 0.32 + i * 0.05, i * 1.7));
        for (int i = 0; i < flyX.length; i++) {
            flyX[i] = r.nextDouble() * W; flyY[i] = r.nextDouble() * H; flyPh[i] = r.nextDouble() * 10;
        }
        staticLayer = renderStatic();
        overlay = renderOverlay();
    }

    private BufferedImage renderStatic() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setPaint(new GradientPaint(0, 0, new Color(24, 46, 50), 0, H, new Color(14, 30, 30)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(6);
        for (int i = 0; i < 2200; i++) {
            g.setColor(new Color(40 + r.nextInt(20), 70 + r.nextInt(30), 66 + r.nextInt(20), 50));
            g.fillRect(r.nextInt(W), r.nextInt(H), 6 + r.nextInt(16), 1);
        }

        for (int i = 0; i < 90; i++) {
            double x = r.nextDouble() * W, y = r.nextDouble() * H;
            if (Math.abs(track.lateral(x, y, track.nearestIndex(x, y))) < track.halfWidth + 30) continue;
            double s = 7 + r.nextDouble() * 9;
            g.setColor(new Color(60, 110, 50));
            g.fill(new Arc2D.Double(x, y, s * 2, s * 1.6, r.nextInt(360), 320, Arc2D.PIE));
            if (r.nextDouble() < 0.2) { g.setColor(new Color(240, 200, 220)); g.fill(new Ellipse2D.Double(x + s * 0.7, y + s * 0.5, 5, 5)); }
        }

        g.setStroke(new BasicStroke((float) (track.halfWidth * 2 + 40), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(46, 70, 34));
        g.draw(track.mid);
        g.setStroke(new BasicStroke((float) (track.halfWidth * 2 + 18), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(64, 86, 40));
        g.draw(track.mid);

        g.setColor(new Color(92, 74, 48));
        g.fill(track.road);
        for (int i = 0; i < 3500; i++) {
            int x = r.nextInt(W), y = r.nextInt(H);
            if (!track.road.contains(x, y)) continue;
            g.setColor(r.nextBoolean() ? new Color(110, 90, 58, 120) : new Color(70, 56, 36, 120));
            g.fillOval(x, y, 3 + r.nextInt(3), 2);
        }
        g.setStroke(new BasicStroke(1.4f));
        g.setColor(new Color(60, 46, 28, 140));
        for (int lane = -1; lane <= 1; lane += 2) {
            Path2D.Double p = new Path2D.Double();
            for (int i = 0; i <= Track.N; i++) {
                Point2D.Double q = track.pointAtOffset(i, lane * 12);
                if (i == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
            }
            g.draw(p);
        }

        g.setStroke(new BasicStroke(1.3f));
        for (int i = 0; i < Track.N; i += 3) {
            for (int s = -1; s <= 1; s += 2) {
                if (r.nextDouble() < 0.5) continue;
                Point2D.Double p = track.pointAtOffset(i, s * (track.halfWidth + 12 + r.nextDouble() * 10));
                g.setColor(new Color(90 + r.nextInt(40), 120 + r.nextInt(40), 50));
                g.draw(new Line2D.Double(p.x, p.y, p.x + (r.nextDouble() - 0.5) * 8, p.y - 6 - r.nextDouble() * 6));
            }
        }

        Point2D.Double a = track.pointAtOffset(0, track.halfWidth), b = track.pointAtOffset(0, -track.halfWidth);
        for (int i = 0; i < 10; i++) {
            double f0 = i / 10.0;
            g.setColor(i % 2 == 0 ? new Color(235, 235, 220) : new Color(30, 30, 30));
            g.fill(new Rectangle2D.Double(b.x + (a.x - b.x) * f0 - 4, b.y + (a.y - b.y) * f0 - 6, 9, 12));
        }

        for (double[] c : cypress) {
            g.setColor(new Color(10, 20, 18, 120));
            g.fill(new Ellipse2D.Double(c[0] - 40 * c[2], c[1] - 10, 90 * c[2], 50 * c[2]));
            g.setColor(new Color(70, 56, 40));
            for (int k = 0; k < 4; k++) {
                double ka = k * 1.6 + c[0];
                g.fill(new Ellipse2D.Double(c[0] + Math.cos(ka) * 26 * c[2], c[1] + Math.sin(ka) * 18 * c[2], 5, 7));
            }
        }
        g.dispose();
        return img;
    }

    private BufferedImage renderOverlay() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), W * 0.7f, new float[]{0.4f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(0, 10, 20, 170)}));
        g.fillRect(0, 0, W, H);
        g.setPaint(new GradientPaint(0, 0, new Color(120, 60, 120, 50), 0, H, new Color(20, 60, 60, 30)));
        g.fillRect(0, 0, W, H);
        g.dispose();
        return img;
    }

    void start() {
        thread = new Thread(this, "atv-loop");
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
        Point2D.Double p1 = track.pointAtOffset(2, -22), p2 = track.pointAtOffset(2, 22);
        Quad a = new Quad(p1.x, p1.y, ang, new Color(220, 60, 40), new Color(255, 210, 60), "P1", ps);
        Quad b = new Quad(p2.x, p2.y, ang, new Color(60, 170, 90), new Color(220, 240, 255), vsComputer ? "CPU" : "P2", ps);
        a.lastArcLen = track.cumulativeLength[track.nearestIndex(a.x, a.y)];
        b.lastArcLen = track.cumulativeLength[track.nearestIndex(b.x, b.y)];
        List<Quad> list = new ArrayList<>();
        list.add(a);
        list.add(b);
        ai = vsComputer ? new AIDriver(b, track) : null;
        particles = ps;
        quads = list;
        countdown = 3.999;
        raceTime = 0;
        finishGrace = -1;
        state = State.COUNTDOWN;
    }

    private void update(double dt) {
        time += dt;
        int pm = pendingMode;
        if (pm != 0) { pendingMode = 0; setupRace(pm == 2); }
        List<Quad> qs = quads;
        for (Gator gt : gators) gt.update(dt, qs);
        for (int i = 0; i < flyX.length; i++) {
            flyPh[i] += dt;
            flyVX[i] += (Math.random() - 0.5) * 60 * dt;
            flyVY[i] += (Math.random() - 0.5) * 60 * dt;
            flyVX[i] = Util.clamp(flyVX[i], -18, 18);
            flyVY[i] = Util.clamp(flyVY[i], -18, 18);
            flyX[i] = (flyX[i] + flyVX[i] * dt + W) % W;
            flyY[i] = (flyY[i] + flyVY[i] * dt + H) % H;
        }
        for (int i = 0; i < mistX.length; i++) { mistX[i] += mistSp[i] * dt; if (mistX[i] > W + 200) mistX[i] = -500; }
        if (state == State.COUNTDOWN) {
            countdown -= dt;
            if (countdown <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt, qs);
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

    private void updateRace(double dt, List<Quad> qs) {
        raceTime += dt;
        Quad a = qs.get(0), b = qs.get(1);
        InputState in1 = readInput(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = vsAI && ai != null ? ai.think(dt, gators, pits, a)
                : readInput(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        if (a.finished) in1 = new InputState();
        if (b.finished) in2 = new InputState();
        boolean mudA = a.inMud, mudB = b.inMud;
        a.update(dt, in1, track, pits);
        b.update(dt, in2, track, pits);
        if (a.inMud && !mudA) splash(a);
        if (b.inMud && !mudB) splash(b);
        collide(a, b);
        for (Gator gt : gators) { gatorHit(a, gt); gatorHit(b, gt); }
        Point2D.Double sp = track.centerline.get(0);
        for (Quad q : qs) {
            if (q.justLapped && !q.finished) {
                particles.burst(sp.x, sp.y, 40, 160, 1.2, 4, new Color(200, 255, 120), Particle.Kind.GLOW, 0);
                particles.addText(sp.x, sp.y - 40, q.label + (q.lap >= TOTAL_LAPS ? " FINISH!" : " LAP " + (q.lap + 1)), new Color(220, 255, 200));
            }
            if (!q.finished && q.lap >= TOTAL_LAPS) {
                q.finished = true;
                q.finishTime = raceTime;
                if (finishGrace < 0) finishGrace = 15;
            }
        }
        if (finishGrace > 0) {
            finishGrace -= dt;
            if (finishGrace <= 0) state = State.FINISHED;
        }
        if (a.finished && b.finished) state = State.FINISHED;
    }

    private void splash(Quad q) {
        particles.burst(q.x, q.y, 22, 220, 0.8, 6, new Color(84, 60, 30), Particle.Kind.DEBRIS, 0);
        particles.addText(q.x, q.y - 28, "BOGGED!", new Color(210, 170, 110));
    }

    private void collide(Quad a, Quad b) {
        if (!a.alive || !b.alive) return;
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
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 8, 140, 0.3, 3, new Color(255, 230, 160), Particle.Kind.SPARK, 0);
        }
    }

    private void gatorHit(Quad q, Gator gt) {
        if (!q.alive) return;
        double d = gt.distTo(q.x, q.y), min = q.radius() + gt.rad;
        if (d < min) {
            double ax = q.x - gt.x, ay = q.y - gt.y, l = Math.max(1e-4, Math.hypot(ax, ay));
            q.x += ax / l * (min - d + 2);
            q.y += ay / l * (min - d + 2);
            if (q.spinTimer <= 0) {
                q.damage(14 + Math.abs(q.speed) * 0.04);
                q.speed *= -0.3;
                q.spinOut(0.7);
                particles.burst(q.x, q.y, 14, 160, 0.5, 5, new Color(120, 200, 190, 200), Particle.Kind.DUST, 0);
                particles.addText(q.x, q.y - 28, "CHOMP!", new Color(160, 255, 120));
            }
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.drawImage(staticLayer, 0, 0, null);
        drawMoonGlint(g);
        for (MudPit p : pits) p.draw(g, time);
        for (Gator gt : gators) gt.draw(g, time, track.halfWidth);
        ParticleSystem ps = particles;
        List<Quad> qs = quads;
        for (Quad q : qs) q.draw(g);
        ps.draw(g);
        drawCypress(g);
        drawMist(g);
        g.drawImage(overlay, 0, 0, null);
        drawFireflies(g);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, qs); drawCountdown(g); break;
            case RACING: drawHud(g, qs); break;
            case FINISHED: drawHud(g, qs); drawFinish(g, qs); break;
        }
    }

    private void drawMoonGlint(Graphics2D g) {
        for (int i = 0; i < 9; i++) {
            double w = 30 + 18 * Math.sin(time * 1.7 + i);
            g.setColor(new Color(220, 230, 255, 40 + i * 6));
            g.fill(new Rectangle2D.Double(1080 - w / 2 + Math.sin(time + i) * 6, 250 + i * 9, w, 2));
        }
    }

    private void drawCypress(Graphics2D g) {
        for (int i = 0; i < cypress.length; i++) {
            double x = cypress[i][0], y = cypress[i][1], s = cypress[i][2];
            double sway = Math.sin(time * 0.8 + i) * 2.5;
            g.setColor(new Color(74, 58, 42));
            g.fill(new Ellipse2D.Double(x - 9 * s, y - 9 * s, 18 * s, 18 * s));
            g.setColor(new Color(26, 52, 34));
            g.fill(new Ellipse2D.Double(x - 46 * s + sway, y - 38 * s, 92 * s, 70 * s));
            g.setColor(new Color(40, 74, 44));
            g.fill(new Ellipse2D.Double(x - 32 * s + sway * 1.3, y - 34 * s, 54 * s, 44 * s));
            g.setColor(new Color(60, 96, 56, 200));
            g.fill(new Ellipse2D.Double(x - 22 * s + sway * 1.5, y - 30 * s, 26 * s, 20 * s));

            g.setColor(new Color(150, 160, 130, 150));
            g.setStroke(new BasicStroke(1.5f));
            for (int k = 0; k < 7; k++) {
                double mx = x - 36 * s + k * 12 * s + sway;
                double my = y + 10 * s + (k % 3) * 4;
                double mv = Math.sin(time * 1.4 + k + i) * 3;
                g.draw(new QuadCurve2D.Double(mx, my, mx + mv, my + 10 * s, mx + mv * 1.6, my + 18 * s));
            }
            g.setStroke(new BasicStroke(1));
        }
    }

    private void drawMist(Graphics2D g) {
        for (int i = 0; i < mistX.length; i++) {
            float a = (float) (0.10 + 0.05 * Math.sin(time * 0.4 + i));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(mistX[i] + 220, mistY[i]), 260, new float[]{0f, 1f},
                    new Color[]{new Color(200, 215, 220, (int) (255 * a)), new Color(200, 215, 220, 0)}));
            g.fill(new Ellipse2D.Double(mistX[i] - 40, mistY[i] - 90, 520, 180));
        }
    }

    private void drawFireflies(Graphics2D g) {
        for (int i = 0; i < flyX.length; i++) {
            double b = Math.sin(flyPh[i] * 2.2 + i);
            if (b < 0.2) continue;
            int a = (int) (220 * (b - 0.2) / 0.8);
            g.setColor(new Color(200, 255, 90, a / 4));
            g.fill(new Ellipse2D.Double(flyX[i] - 7, flyY[i] - 7, 14, 14));
            g.setColor(new Color(240, 255, 160, a));
            g.fill(new Ellipse2D.Double(flyX[i] - 1.8, flyY[i] - 1.8, 3.6, 3.6));
        }
    }

    private void centerText(Graphics2D g, String s, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void glowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(0, 0, 0, 200));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(0, 15, 15, 150));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("Serif", Font.BOLD, 76));
        glowText(g, "ATV SWAMP RALLY", 220, new Color(180, 240, 110));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        glowText(g, "EXTREME SPORTS RACING #6  -  Misty Bayou at Dusk", 262, new Color(220, 240, 210));
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        glowText(g, "[1]  Two Players          [2]  vs Computer", 350, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        glowText(g, "P1: W A S D  +  SPACE boost        P2: Arrow keys  +  ENTER boost", 400, new Color(210, 230, 200));
        glowText(g, "Mud pits bog you down and fling muck. Stay on the levee - the water is slow.", 450, new Color(220, 190, 130));
        glowText(g, "Watch the gators drifting across the track: one bite = big damage + spin.", 476, new Color(160, 255, 120));
        glowText(g, "3 laps  |  ESC quits", 530, new Color(200, 220, 200));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("Serif", Font.BOLD, 110));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        glowText(g, txt, H / 2 + 30, new Color(200, 255, 120));
    }

    private void drawHud(Graphics2D g, List<Quad> qs) {
        if (qs.size() < 2) return;
        Quad a = qs.get(0), b = qs.get(1);
        panel(g, a, 14);
        panel(g, b, W - 234);
        g.setColor(new Color(0, 20, 20, 170));
        g.fillRoundRect(W / 2 - 150, 8, 300, 40, 14, 14);
        g.setFont(new Font("Monospaced", Font.BOLD, 18));
        g.setColor(new Color(220, 255, 210));
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? a.label : b.label;
        centerText(g, String.format("TIME %6.1fs   LEAD %s", raceTime, lead), 34);
    }

    private void panel(Graphics2D g, Quad q, int x) {
        g.setColor(new Color(0, 20, 20, 180));
        g.fillRoundRect(x, 8, 220, 80, 14, 14);
        g.setColor(q.body);
        g.fillRoundRect(x, 8, 8, 80, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(q.label + "  LAP " + Math.min(q.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (q.finished ? "  DONE" : ""), x + 16, 28);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, 45);
        g.drawString("BST", x + 16, 61);
        bar(g, x + 44, 37, 166, 9, q.health / 100.0, q.health > 50 ? new Color(140, 230, 110) : q.health > 25 ? Color.ORANGE : Color.RED);
        bar(g, x + 44, 53, 166, 9, q.boostFuel / 100.0, new Color(120, 255, 170));
        g.setColor(q.inMud ? new Color(230, 180, 110) : q.inWater ? new Color(140, 220, 230) : new Color(190, 210, 190));
        g.drawString(q.inMud ? "BOGGED IN MUD!" : q.inWater ? "IN THE WATER" : "on the levee", x + 16, 80);
    }

    private void bar(Graphics2D g, int x, int y, int w, int h, double f, Color c) {
        g.setColor(new Color(0, 0, 0, 200));
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(c);
        g.fillRoundRect(x, y, (int) (w * Util.clamp(f, 0, 1)), h, 6, 6);
    }

    private void drawFinish(Graphics2D g, List<Quad> qs) {
        g.setColor(new Color(0, 15, 15, 170));
        g.fillRect(0, 0, W, H);
        Quad a = qs.get(0), b = qs.get(1);
        Quad win = (a.finished && b.finished) ? (a.finishTime <= b.finishTime ? a : b) : (a.finished ? a : b);
        g.setFont(new Font("Serif", Font.BOLD, 62));
        glowText(g, "RALLY OVER", H / 2 - 80, new Color(190, 255, 120));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        glowText(g, "WINNER: " + win.label + String.format("  (%.1fs)", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        glowText(g, "R = rematch     M = menu", H / 2 + 40, new Color(210, 230, 200));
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
