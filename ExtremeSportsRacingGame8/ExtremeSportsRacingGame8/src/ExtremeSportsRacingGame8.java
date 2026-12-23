import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame8 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Snowmobile Avalanche - Extreme Sports Racing #8");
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

class Avalanche {
    enum Phase { IDLE, WARNING, WAVE }

    static final double[] CHUTES = {250, 560, 900};
    static final double CHUTE_W = 210, BAND = 80, SPEED = 240;
    Phase phase = Phase.IDLE;
    double timer = 7, front, powder, powderX;
    int chute;
    int waveId;
    private final Random rnd = new Random();

    void update(double dt) {
        powder = Math.max(0, powder - dt / 7.0);
        timer -= dt;
        switch (phase) {
            case IDLE:
                if (timer <= 0) { phase = Phase.WARNING; timer = 3.0; chute = rnd.nextInt(CHUTES.length); }
                break;
            case WARNING:
                if (timer <= 0) { phase = Phase.WAVE; front = 70; waveId++; }
                break;
            case WAVE:
                front += SPEED * dt;
                if (front > Util.H + BAND + 20) {
                    phase = Phase.IDLE;
                    timer = 8 + rnd.nextDouble() * 4;
                    powder = 1;
                    powderX = x0();
                }
                break;
        }
    }

    double x0() { return CHUTES[chute]; }

    boolean inChute(double x) { return x > x0() && x < x0() + CHUTE_W; }

    boolean hits(double x, double y) { return phase == Phase.WAVE && inChute(x) && y > front - BAND && y < front + 12; }

    boolean inPowder(double x, double y) { return powder > 0.25 && x > powderX && x < powderX + CHUTE_W && y > 90; }

    double shake() {
        if (phase == Phase.WARNING) return 1.5 + (3 - timer) * 2.2;
        if (phase == Phase.WAVE) return 6;
        return 0;
    }

    void draw(Graphics2D g, double t) {
        if (powder > 0) {
            g.setColor(new Color(250, 252, 255, (int) (150 * powder)));
            Path2D.Double p = new Path2D.Double();
            p.moveTo(powderX, 90);
            for (double y = 90; y <= Util.H; y += 20) p.lineTo(powderX + Math.sin(y * 0.05) * 10, y);
            p.lineTo(powderX + CHUTE_W, Util.H);
            for (double y = Util.H; y >= 90; y -= 20) p.lineTo(powderX + CHUTE_W + Math.sin(y * 0.05 + 1) * 10, y);
            p.closePath();
            g.fill(p);
        }
        if (phase == Phase.WARNING) {
            int a = (int) (60 + 50 * Math.sin(t * 14));
            g.setColor(new Color(255, 60, 60, Math.max(0, a)));
            g.fill(new Rectangle2D.Double(x0(), 80, CHUTE_W, Util.H - 80));
            g.setColor(new Color(255, 230, 230, 200));
            g.setStroke(new BasicStroke(3, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10, new float[]{14, 10}, (float) (t * 40)));
            g.draw(new Line2D.Double(x0(), 80, x0(), Util.H));
            g.draw(new Line2D.Double(x0() + CHUTE_W, 80, x0() + CHUTE_W, Util.H));
            g.setStroke(new BasicStroke(1));
            for (int i = 0; i < 6; i++) {
                double px = x0() + 20 + i * 34 + Math.sin(t * 7 + i) * 6;
                double py = 70 + ((t * 60 + i * 23) % 40);
                g.setColor(new Color(255, 255, 255, 180));
                g.fill(new Ellipse2D.Double(px - 8, py - 6, 16, 12));
            }
        } else if (phase == Phase.WAVE) {
            double top = 70;
            g.setPaint(new GradientPaint(0, (float) top, new Color(235, 242, 255, 140), 0, (float) front, new Color(255, 255, 255, 230)));
            Path2D.Double body = new Path2D.Double();
            body.moveTo(x0() - 10, top);
            body.lineTo(x0() + CHUTE_W + 10, top);
            int n = 14;
            for (int i = n; i >= 0; i--) {
                double px = x0() - 10 + (CHUTE_W + 20) * i / n;
                double py = front + Math.sin(i * 1.3 + t * 9) * 12 + Math.cos(i * 0.7 - t * 6) * 6;
                body.lineTo(px, py);
            }
            body.closePath();
            g.fill(body);
            for (int i = 0; i < 16; i++) {
                double px = x0() + CHUTE_W * ((i * 0.618 + t * 0.7) % 1.0);
                double py = front - 10 + Math.sin(t * 11 + i) * 10;
                double r = 10 + (i % 4) * 5;
                g.setColor(new Color(255, 255, 255, 200));
                g.fill(new Ellipse2D.Double(px - r, py - r, r * 2, r * 2));
                g.setColor(new Color(200, 215, 240, 120));
                g.fill(new Ellipse2D.Double(px - r * 0.4, py, r, r * 0.6));
            }
        }
    }
}

class Obstacle {
    final double x, y, radius;
    final boolean tree;

    Obstacle(double x, double y, double radius, boolean tree) { this.x = x; this.y = y; this.radius = radius; this.tree = tree; }

    void draw(Graphics2D g) {
        g.setColor(new Color(90, 110, 160, 70));
        g.fill(new Ellipse2D.Double(x - radius + 6, y - radius * 0.4 + 6, radius * 2.4, radius * 1.2));
        if (tree) {
            for (int l = 0; l < 3; l++) {
                double r = radius * (1 - l * 0.3);
                g.setColor(l == 0 ? new Color(20, 60, 60) : l == 1 ? new Color(30, 80, 76) : new Color(230, 240, 250));
                Path2D.Double s = new Path2D.Double();
                for (int k = 0; k < 14; k++) {
                    double a = Math.PI * k / 7, rr = k % 2 == 0 ? r : r * 0.6;
                    if (k == 0) s.moveTo(x + Math.cos(a) * rr, y + Math.sin(a) * rr); else s.lineTo(x + Math.cos(a) * rr, y + Math.sin(a) * rr);
                }
                s.closePath();
                g.fill(s);
            }
        } else {
            g.setColor(new Color(120, 160, 200));
            g.fill(new Ellipse2D.Double(x - radius, y - radius, radius * 2, radius * 1.8));
            g.setColor(new Color(190, 225, 250));
            g.fill(new Ellipse2D.Double(x - radius * 0.7, y - radius * 0.9, radius * 1.1, radius * 0.8));
            g.setColor(new Color(255, 255, 255));
            g.fill(new Ellipse2D.Double(x - radius * 0.4, y - radius * 0.7, radius * 0.4, radius * 0.25));
        }
    }
}

class Sled {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, inPowder;
    double respawnTimer, spinTimer, buried, treadPhase;
    int lap, lastWaveHit = -1, burials;
    double lastArcLen, unwrappedDistance;
    boolean finished, justLapped;
    double finishTime = -1;
    final Color body, suit;
    final String label;
    final ParticleSystem ps;

    static final double MAX_SPEED = 400, MAX_REVERSE = -130, ACCEL = 300, BRAKE = 520, FRICTION = 90;
    static final double TURN_RATE = 2.9, GRIP = 5.2, BOOST_MULT = 1.45, RADIUS = 16;

    private double fxTimer;

    Sled(double x, double y, double angle, Color body, Color suit, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle; this.body = body; this.suit = suit; this.label = label; this.ps = ps;
    }

    void bury(int waveId) {
        if (!alive || lastWaveHit == waveId) return;
        lastWaveHit = waveId;
        burials++;
        buried = 1.4;
        speed = 0;
        vx *= 0.1;
        vy *= 0.1;
        ps.burst(x, y, 30, 200, 1.0, 9, new Color(250, 252, 255), Particle.Kind.DUST, 0);
        ps.addText(x, y - 30, "BURIED!", new Color(160, 220, 255));
        damage(24);
    }

    void update(double dt, InputState in, Track track, Avalanche av) {
        justLapped = false;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        int idx = track.nearestIndex(x, y);
        boolean onTrack = Math.abs(track.lateral(x, y, idx)) < track.halfWidth;
        inPowder = av.inPowder(x, y);
        if (buried > 0) {
            buried -= dt;
            speed = 0;
            vx *= Math.pow(0.05, dt);
            vy *= Math.pow(0.05, dt);
            boosting = false;
            if (buried <= 0) ps.burst(x, y, 14, 120, 0.6, 6, Color.WHITE, Particle.Kind.DUST, 0);
        } else if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 6 * dt;
            speed *= Math.pow(0.35, dt);
            boosting = false;
        } else {
            applyControls(dt, in, onTrack);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = Math.max(1.6, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 3.0);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        if (x < 12 || x > Util.W - 12) { x = Util.clamp(x, 12, Util.W - 12); speed *= 0.5; vx *= -0.3; }
        if (y < 85 || y > Util.H - 12) { y = Util.clamp(y, 85, Util.H - 12); speed *= 0.5; vy *= -0.3; }
        treadPhase += speed * dt * 0.2;

        double s = track.cumulativeLength[track.nearestIndex(x, y)];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int nl = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (nl > lap) justLapped = true;
        lap = nl;

        if (boosting) boostFuel = Math.max(0, boostFuel - 30 * dt);
        else boostFuel = Math.min(100, boostFuel + 9 * dt);
        emitFx(dt, onTrack);
    }

    private void applyControls(double dt, InputState in, boolean onTrack) {
        boosting = in.boost && boostFuel > 4 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1.0) * (onTrack ? 1.0 : 0.55) * (inPowder ? 0.6 : 1.0);
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1.0) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.5) * dt;
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        if (speed > top) speed = Math.max(top, speed - 300 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }

    private void emitFx(double dt, boolean onTrack) {
        fxTimer -= dt;
        double sp = Math.hypot(vx, vy);
        if (sp < 30 || fxTimer > 0) return;
        fxTimer = boosting || inPowder ? 0.02 : 0.045;
        double rx = x - Math.cos(angle) * 17, ry = y - Math.sin(angle) * 17;
        int n = boosting || inPowder || !onTrack ? 3 : 1;
        for (int i = 0; i < n; i++) {
            double a = angle + Math.PI + (Math.random() - 0.5) * 0.9;
            double v = 60 + Math.random() * (boosting ? 200 : 90);
            ps.add(new Particle(rx, ry, Math.cos(a) * v, Math.sin(a) * v, 0.7, 5 + Math.random() * 5, 12,
                    new Color(245, 250, 255, 170), Particle.Kind.DUST));
        }
        if (Math.random() < 0.3) ps.add(new Particle(rx, ry, -vx * 0.1, -vy * 0.1, 0.9, 6, 10, new Color(160, 170, 190, 80), Particle.Kind.DUST));
    }

    void damage(double amt) {
        if (!alive) return;
        health -= amt;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.2;
            buried = 0;
            ps.burst(x, y, 24, 170, 0.9, 6, new Color(60, 70, 90), Particle.Kind.DEBRIS, 0);
            ps.burst(x, y, 20, 130, 1.2, 12, new Color(255, 255, 255, 200), Particle.Kind.DUST, 0);
            ps.addText(x, y - 22, "WIPED OUT", new Color(255, 140, 140));
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = 0; vx = 0; vy = 0; spinTimer = 0; buried = 0;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.tangentAngle(idx);
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    double radius() { return RADIUS; }

    void draw(Graphics2D g, double t) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        g.translate(x + 5, y + 6);
        g.rotate(angle);
        g.setColor(new Color(70, 90, 140, 80));
        g.fill(new RoundRectangle2D.Double(-20, -11, 42, 22, 10, 10));
        g.setTransform(old);
        g.translate(x, y);
        g.rotate(angle);
        g.setColor(new Color(30, 30, 36));
        g.fill(new RoundRectangle2D.Double(-20, -7, 20, 14, 4, 4));
        g.setColor(new Color(80, 80, 90));
        double off = treadPhase % 4;
        for (double k = -19 + off; k < -1; k += 4) g.fill(new Rectangle2D.Double(k, -7, 1.4, 14));
        g.setColor(new Color(40, 40, 46));
        g.fill(new RoundRectangle2D.Double(8, -11, 18, 3.5, 3, 3));
        g.fill(new RoundRectangle2D.Double(8, 7.5, 18, 3.5, 3, 3));
        g.setStroke(new BasicStroke(1.6f));
        g.draw(new Line2D.Double(10, -9, 6, -6));
        g.draw(new Line2D.Double(10, 9, 6, 6));
        g.setColor(body);
        Path2D.Double hull = new Path2D.Double();
        hull.moveTo(-16, -9);
        hull.lineTo(8, -10);
        hull.quadTo(20, -6, 21, 0);
        hull.quadTo(20, 6, 8, 10);
        hull.lineTo(-16, 9);
        hull.closePath();
        g.fill(hull);
        g.setColor(Util.mix(body, Color.WHITE, 0.45));
        g.fill(new RoundRectangle2D.Double(10, -6, 8, 12, 4, 4));
        g.setColor(new Color(150, 200, 255, 170));
        g.fill(new RoundRectangle2D.Double(5, -7, 5, 14, 3, 3));
        g.setColor(new Color(25, 25, 30));
        g.fill(new RoundRectangle2D.Double(-15, -4.5, 16, 9, 4, 4));
        g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(4, -11, 4, 11));
        g.setColor(suit);
        g.fill(new Ellipse2D.Double(-10, -7.5, 14, 15));
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-1, -6, 4, -10));
        g.draw(new Line2D.Double(-1, 6, 4, 10));
        g.setColor(Util.mix(suit, Color.BLACK, 0.4));
        g.fill(new Ellipse2D.Double(-6, -5.5, 11, 11));
        g.setColor(new Color(255, 200, 60));
        g.fill(new Rectangle2D.Double(1.5, -3.5, 3, 7));
        g.setColor(new Color(255, 250, 200));
        g.fill(new Ellipse2D.Double(19, -2, 3, 4));
        g.setStroke(new BasicStroke(1));
        if (boosting) {
            g.setColor(new Color(160, 220, 255, 170));
            g.fill(new Ellipse2D.Double(-30, -4, 11, 8));
        }
        g.setTransform(old);
        if (buried > 0) {
            double f = Util.clamp(buried / 1.4, 0, 1);
            g.setColor(new Color(250, 252, 255, (int) (230 * f)));
            g.fill(new Ellipse2D.Double(x - 24, y - 18, 48, 36));
            g.setColor(new Color(210, 225, 245, (int) (200 * f)));
            g.fill(new Ellipse2D.Double(x - 14, y - 4, 26, 14));
            g.setColor(new Color(40, 40, 60, (int) (200 * f)));
            g.fill(new Ellipse2D.Double(x - 4 + Math.sin(t * 20) * 2, y - 8, 8, 6));
        }
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(new Color(20, 30, 60));
        g.drawString(label, (int) x - 8 + 1, (int) y - 23);
        g.setColor(Color.WHITE);
        g.drawString(label, (int) x - 8, (int) y - 24);
        double hp = Util.clamp(health / 100.0, 0, 1);
        g.setColor(new Color(20, 30, 60, 160));
        g.fillRect((int) x - 15, (int) y - 20, 30, 3);
        g.setColor(hp > 0.5 ? new Color(110, 230, 170) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 15, (int) y - 20, (int) (30 * hp), 3);
    }
}

class AIDriver {
    private final Sled s;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer;

    AIDriver(Sled s, Track track) { this.s = s; this.track = track; }

    InputState think(double dt, List<Obstacle> obstacles, Avalanche av, Sled other) {
        InputState in = new InputState();
        int idx = track.nearestIndex(s.x, s.y);
        Point2D.Double target = track.centerline.get((idx + 17) % Track.N);
        stuckTimer = Math.abs(s.speed) < 25 && s.spinTimer <= 0 && s.buried <= 0 ? stuckTimer + dt : 0;
        if (stuckTimer > 0.8) { reverseTimer = 0.7; stuckTimer = 0; }
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            double back = Util.normAngle(Math.atan2(target.y - s.y, target.x - s.x) - s.angle);
            in.throttle = -1;
            in.steer = back > 0 ? -1 : 1;
            return in;
        }
        double diff = Util.normAngle(Math.atan2(target.y - s.y, target.x - s.x) - s.angle);
        for (Obstacle o : obstacles) {
            double dx = o.x - s.x, dy = o.y - s.y, d = Math.hypot(dx, dy);
            if (d < 85) {
                double a = Util.normAngle(Math.atan2(dy, dx) - s.angle);
                if (Math.abs(a) < 0.8) diff += a < 0 ? 0.5 : -0.5;
            }
        }
        if (other != null && other.alive && Math.hypot(other.x - s.x, other.y - s.y) < 50) {
            double a = Util.normAngle(Math.atan2(other.y - s.y, other.x - s.x) - s.angle);
            if (Math.abs(a) < 0.6) diff += a < 0 ? 0.3 : -0.3;
        }
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double curve = Math.abs(track.curvatureAhead(idx, 30));
        in.throttle = Math.abs(diff) > 1.2 ? 0.2 : (curve > 0.9 && s.speed > 280 ? 0 : 1);
        boolean danger = av.phase != Avalanche.Phase.IDLE && !av.inChute(s.x) && av.inChute(s.x + Math.cos(s.angle) * 120)
                && (av.phase == Avalanche.Phase.WARNING || (av.front < s.y + 40 && av.front > s.y - 200));
        if (danger) in.throttle = -0.6;
        boolean escape = av.phase != Avalanche.Phase.IDLE && av.inChute(s.x);
        boostCooldown -= dt;
        if ((escape && s.boostFuel > 10) || (Math.abs(diff) < 0.2 && curve < 0.45 && boostCooldown <= 0 && s.boostFuel > 35)) {
            in.boost = true;
            if (!escape && Math.random() < 0.02) boostCooldown = 1.5;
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
    private volatile List<Sled> sleds = new ArrayList<>();
    private final List<Obstacle> obstacles = new ArrayList<>();
    private final Avalanche avalanche = new Avalanche();
    private volatile ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private double countdown, raceTime, time, finishGrace = -1;
    private volatile double shakeX, shakeY;
    private final BufferedImage staticLayer, overlay;
    private final double[] flakeX = new double[160], flakeY = new double[160], flakeS = new double[160];
    private final double[] starX = new double[60], starY = new double[60];

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        List<Point2D.Double> raw = new ArrayList<>();
        int m = 2400;
        for (int i = 0; i < m; i++) {
            double t = Math.PI / 2 + Util.TWO_PI * i / m;
            raw.add(new Point2D.Double(640 + 520 * Math.cos(t) * (0.9 + 0.1 * Math.cos(t)), 402 + 235 * Math.sin(t) * (1 + 0.16 * Math.cos(t))));
        }
        track = new Track(raw, 112);
        Random r = new Random(88);
        for (int i = 20; i < Track.N; i += 26) {
            double side = r.nextBoolean() ? 1 : -1;
            Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 18 + r.nextDouble() * 26));
            if (p.y < 100 || p.y > H - 15) continue;
            obstacles.add(new Obstacle(p.x, p.y, 12 + r.nextDouble() * 6, r.nextBoolean()));
        }
        int[] onTrack = {60, 230, 380, 520};
        for (int idx : onTrack) {
            Point2D.Double p = track.pointAtOffset(idx, (r.nextBoolean() ? 1 : -1) * track.halfWidth * 0.5);
            obstacles.add(new Obstacle(p.x, p.y, 11, false));
        }
        for (int i = 0; i < flakeX.length; i++) { flakeX[i] = r.nextDouble() * W; flakeY[i] = r.nextDouble() * H; flakeS[i] = 0.6 + r.nextDouble() * 2.2; }
        for (int i = 0; i < starX.length; i++) { starX[i] = r.nextDouble() * W; starY[i] = r.nextDouble() * 60; }
        staticLayer = renderStatic();
        overlay = renderOverlay();
    }

    private BufferedImage renderStatic() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(8, 14, 40), 0, 90, new Color(30, 40, 80)));
        g.fillRect(0, 0, W, 90);
        Random r = new Random(9);
        g.setColor(new Color(70, 80, 120));
        Path2D.Double far = new Path2D.Double();
        far.moveTo(0, 90);
        for (int x = 0; x <= W; x += 40) far.lineTo(x, 50 + r.nextInt(25));
        far.lineTo(W, 90);
        far.closePath();
        g.fill(far);
        Path2D.Double near = new Path2D.Double();
        near.moveTo(0, 95);
        double[] peaks = {0, 60, 130, 210, 300, 360, 470, 560, 640, 720, 830, 900, 1010, 1100, 1180, 1280};
        for (int i = 0; i < peaks.length; i++) near.lineTo(peaks[i], i % 2 == 0 ? 88 - r.nextInt(8) : 40 + r.nextInt(20));
        near.lineTo(W, 95);
        near.closePath();
        g.setPaint(new GradientPaint(0, 40, new Color(220, 230, 250), 0, 95, new Color(130, 150, 190)));
        g.fill(near);
        g.setPaint(new GradientPaint(0, 90, new Color(200, 214, 236), 0, H, new Color(236, 242, 252)));
        g.fillRect(0, 90, W, H - 90);
        g.setStroke(new BasicStroke(1.2f));
        for (int i = 0; i < 260; i++) {
            double x = r.nextDouble() * W, y = 95 + r.nextDouble() * (H - 95);
            g.setColor(new Color(170, 190, 220, 90));
            g.draw(new QuadCurve2D.Double(x, y, x + 20, y - 4, x + 40 + r.nextInt(30), y));
        }
        g.setStroke(new BasicStroke((float) (track.halfWidth * 2 + 18), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(176, 192, 222));
        g.draw(track.mid);
        g.setColor(new Color(214, 224, 240));
        g.fill(track.road);
        g.setStroke(new BasicStroke(1));
        g.setColor(new Color(186, 200, 226, 140));
        for (int i = 0; i < Track.N; i += 2) {
            Point2D.Double a = track.pointAtOffset(i, track.halfWidth - 4), b = track.pointAtOffset(i, -track.halfWidth + 4);
            g.draw(new Line2D.Double(a, b));
        }
        g.setStroke(new BasicStroke(3));
        g.setColor(new Color(150, 170, 205));
        g.draw(track.edgeA);
        g.draw(track.edgeB);
        for (int i = 0; i < Track.N; i += 16) {
            for (int s = -1; s <= 1; s += 2) {
                Point2D.Double p = track.pointAtOffset(i, s * (track.halfWidth + 6));
                g.setColor(new Color(230, 80, 40));
                g.fill(new Rectangle2D.Double(p.x - 2, p.y - 2, 4, 4));
            }
        }
        Point2D.Double a = track.pointAtOffset(0, track.halfWidth), b = track.pointAtOffset(0, -track.halfWidth);
        for (int i = 0; i < 12; i++) {
            double f0 = i / 12.0;
            g.setColor(i % 2 == 0 ? new Color(30, 40, 70) : new Color(250, 250, 255));
            g.fill(new Rectangle2D.Double(b.x + (a.x - b.x) * f0 - 4, b.y + (a.y - b.y) * f0 - 5, 9, 10));
        }
        g.setColor(new Color(120, 140, 180));
        g.setFont(new Font("SansSerif", Font.BOLD, 12));
        for (double cx : Avalanche.CHUTES) {
            g.fill(new Rectangle2D.Double(cx + Avalanche.CHUTE_W / 2 - 18, 92, 36, 8));
            g.setColor(new Color(255, 190, 40));
            Path2D.Double tri = new Path2D.Double();
            tri.moveTo(cx + Avalanche.CHUTE_W / 2, 100);
            tri.lineTo(cx + Avalanche.CHUTE_W / 2 - 9, 116);
            tri.lineTo(cx + Avalanche.CHUTE_W / 2 + 9, 116);
            tri.closePath();
            g.fill(tri);
            g.setColor(Color.BLACK);
            g.drawString("!", (int) (cx + Avalanche.CHUTE_W / 2) - 2, 114);
            g.setColor(new Color(120, 140, 180));
        }
        g.dispose();
        return img;
    }

    private BufferedImage renderOverlay() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(20, 30, 90, 70), 0, H, new Color(40, 0, 80, 60)));
        g.fillRect(0, 0, W, H);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), W * 0.72f, new float[]{0.5f, 1f},
                new Color[]{new Color(0, 0, 0, 0), new Color(5, 10, 40, 150)}));
        g.fillRect(0, 0, W, H);
        g.dispose();
        return img;
    }

    void start() {
        thread = new Thread(this, "snow-loop");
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
        Point2D.Double p1 = track.pointAtOffset(2, -24), p2 = track.pointAtOffset(2, 24);
        Sled a = new Sled(p1.x, p1.y, ang, new Color(240, 60, 70), new Color(30, 30, 50), "P1", ps);
        Sled b = new Sled(p2.x, p2.y, ang, new Color(250, 200, 40), new Color(40, 90, 170), vsComputer ? "CPU" : "P2", ps);
        a.lastArcLen = track.cumulativeLength[track.nearestIndex(a.x, a.y)];
        b.lastArcLen = track.cumulativeLength[track.nearestIndex(b.x, b.y)];
        List<Sled> list = new ArrayList<>();
        list.add(a);
        list.add(b);
        ai = vsComputer ? new AIDriver(b, track) : null;
        particles = ps;
        sleds = list;
        countdown = 3.999;
        raceTime = 0;
        finishGrace = -1;
        state = State.COUNTDOWN;
    }

    private void update(double dt) {
        time += dt;
        int pm = pendingMode;
        if (pm != 0) { pendingMode = 0; setupRace(pm == 2); }
        for (int i = 0; i < flakeX.length; i++) {
            flakeY[i] += (14 + flakeS[i] * 18) * dt;
            flakeX[i] += (Math.sin(time * 0.8 + i) * 10 + 12) * dt * flakeS[i] * 0.6;
            if (flakeY[i] > H) { flakeY[i] = -5; flakeX[i] = Math.random() * W; }
            if (flakeX[i] > W) flakeX[i] = 0;
        }
        List<Sled> ss = sleds;
        if (state == State.RACING) avalanche.update(dt);
        double sh = state == State.RACING ? avalanche.shake() : 0;
        shakeX = sh * Math.sin(time * 53);
        shakeY = sh * Math.cos(time * 41);
        if (state == State.COUNTDOWN) {
            countdown -= dt;
            if (countdown <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt, ss);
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

    private void updateRace(double dt, List<Sled> ss) {
        raceTime += dt;
        Sled a = ss.get(0), b = ss.get(1);
        InputState in1 = readInput(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = vsAI && ai != null ? ai.think(dt, obstacles, avalanche, a)
                : readInput(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        if (a.finished) in1 = new InputState();
        if (b.finished) in2 = new InputState();
        a.update(dt, in1, track, avalanche);
        b.update(dt, in2, track, avalanche);
        for (Sled s : ss) if (avalanche.hits(s.x, s.y)) s.bury(avalanche.waveId);
        if (avalanche.phase == Avalanche.Phase.WAVE && Math.random() < 0.5) {
            double px = avalanche.x0() + Math.random() * Avalanche.CHUTE_W;
            particles.add(new Particle(px, avalanche.front, (Math.random() - 0.5) * 120, 60 + Math.random() * 120, 0.7, 8, 14,
                    new Color(255, 255, 255, 200), Particle.Kind.DUST));
        }
        collide(a, b);
        for (Obstacle o : obstacles) { hit(a, o); hit(b, o); }
        Point2D.Double sp = track.centerline.get(0);
        for (Sled s : ss) {
            if (s.justLapped && !s.finished) {
                particles.burst(sp.x, sp.y, 40, 170, 1.2, 4, new Color(140, 255, 200), Particle.Kind.GLOW, 0);
                particles.addText(sp.x, sp.y - 40, s.label + (s.lap >= TOTAL_LAPS ? " FINISH!" : " LAP " + (s.lap + 1)), new Color(220, 255, 240));
            }
            if (!s.finished && s.lap >= TOTAL_LAPS) {
                s.finished = true;
                s.finishTime = raceTime;
                if (finishGrace < 0) finishGrace = 15;
            }
        }
        if (finishGrace > 0) {
            finishGrace -= dt;
            if (finishGrace <= 0) state = State.FINISHED;
        }
        if (a.finished && b.finished) state = State.FINISHED;
    }

    private void collide(Sled a, Sled b) {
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
            if (rel > 150) { a.spinOut(0.4); b.spinOut(0.4); }
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 10, 140, 0.3, 3, new Color(200, 230, 255), Particle.Kind.SPARK, 0);
        }
    }

    private void hit(Sled s, Obstacle o) {
        if (!s.alive) return;
        double dx = s.x - o.x, dy = s.y - o.y, d = Math.hypot(dx, dy), min = s.radius() + o.radius;
        if (d < min && d > 1e-4) {
            s.x += dx / d * (min - d);
            s.y += dy / d * (min - d);
            double impact = Math.abs(s.speed);
            s.damage(impact * 0.035);
            s.speed *= -0.3;
            if (impact > 120) s.spinOut(0.45);
            particles.burst(o.x, o.y, 10, 110, 0.5, 4, o.tree ? new Color(40, 90, 80) : new Color(170, 210, 240), Particle.Kind.DEBRIS, 0);
        }
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setColor(new Color(8, 14, 40));
        g.fillRect(0, 0, W, H);
        AffineTransform base = g.getTransform();
        g.translate(shakeX, shakeY);
        g.drawImage(staticLayer, 0, 0, null);
        drawSky(g);
        drawAuroraGlow(g);
        for (Obstacle o : obstacles) o.draw(g);
        ParticleSystem ps = particles;
        List<Sled> ss = sleds;
        for (Sled s : ss) s.draw(g, time);
        ps.draw(g);
        avalanche.draw(g, time);
        g.drawImage(overlay, 0, 0, null);
        drawSnow(g);
        g.setTransform(base);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, ss); drawCountdown(g); break;
            case RACING: drawHud(g, ss); break;
            case FINISHED: drawHud(g, ss); drawFinish(g, ss); break;
        }
    }

    private void drawSky(Graphics2D g) {
        Shape clip = g.getClip();
        g.clip(new Rectangle(0, 0, W, 70));
        for (int i = 0; i < starX.length; i++) {
            int a = (int) (120 + 120 * Math.sin(time * 2 + i * 1.7));
            g.setColor(new Color(255, 255, 255, Math.max(0, Math.min(255, a))));
            g.fill(new Ellipse2D.Double(starX[i], starY[i], 1.8, 1.8));
        }
        Color[] cols = {new Color(80, 255, 160), new Color(120, 220, 255), new Color(200, 110, 255)};
        for (int k = 0; k < 3; k++) {
            Path2D.Double band = new Path2D.Double();
            double base = 18 + k * 12;
            band.moveTo(0, base);
            for (int x = 0; x <= W; x += 20) band.lineTo(x, base + Math.sin(x * 0.008 + time * (0.5 + k * 0.2) + k) * 12 + Math.sin(x * 0.021 - time) * 5);
            for (int x = W; x >= 0; x -= 20) band.lineTo(x, base + 26 + Math.sin(x * 0.008 + time * (0.5 + k * 0.2) + k + 0.4) * 10);
            band.closePath();
            int a = (int) (70 + 40 * Math.sin(time * 0.9 + k * 2));
            g.setPaint(new GradientPaint(0, (float) base, Util.alpha(cols[k], a), 0, (float) (base + 30), Util.alpha(cols[k], 0)));
            g.fill(band);
        }
        g.setClip(clip);
    }

    private void drawAuroraGlow(Graphics2D g) {
        int a = (int) (22 + 14 * Math.sin(time * 0.7));
        g.setPaint(new RadialGradientPaint(new Point2D.Double(400 + Math.sin(time * 0.2) * 200, 200), 520, new float[]{0f, 1f},
                new Color[]{new Color(90, 255, 170, a), new Color(90, 255, 170, 0)}));
        g.fillRect(0, 90, W, H - 90);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(950 + Math.cos(time * 0.17) * 180, 300), 480, new float[]{0f, 1f},
                new Color[]{new Color(190, 110, 255, a), new Color(190, 110, 255, 0)}));
        g.fillRect(0, 90, W, H - 90);
    }

    private void drawSnow(Graphics2D g) {
        for (int i = 0; i < flakeX.length; i++) {
            g.setColor(new Color(255, 255, 255, (int) (110 + flakeS[i] * 45)));
            g.fill(new Ellipse2D.Double(flakeX[i], flakeY[i], flakeS[i] * 1.6, flakeS[i] * 1.6));
        }
    }

    private void centerText(Graphics2D g, String s, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(5, 10, 40, 210));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(5, 10, 40, 160));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD, 72));
        shadowText(g, "SNOWMOBILE AVALANCHE", 220, new Color(170, 240, 255));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "EXTREME SPORTS RACING #8  -  Arctic Tundra under the Aurora", 262, new Color(200, 255, 220));
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        shadowText(g, "[1]  Two Players          [2]  vs Computer", 350, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D  +  SPACE boost        P2: Arrow keys  +  ENTER boost", 400, new Color(220, 230, 255));
        shadowText(g, "When the ground rumbles and a chute flashes red, an avalanche is coming.", 450, new Color(255, 200, 200));
        shadowText(g, "Get out of the chute - the snow wave buries you (stopped + damage) and leaves deep powder.", 476, new Color(255, 200, 200));
        shadowText(g, "3 laps  |  ESC quits", 530, new Color(200, 220, 255));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD, 110));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        shadowText(g, txt, H / 2 + 30, new Color(170, 240, 255));
    }

    private void drawHud(Graphics2D g, List<Sled> ss) {
        if (ss.size() < 2) return;
        Sled a = ss.get(0), b = ss.get(1);
        panel(g, a, 14);
        panel(g, b, W - 234);
        g.setColor(new Color(5, 10, 40, 185));
        g.fillRoundRect(W / 2 - 150, 8, 300, 40, 14, 14);
        g.setFont(new Font("Monospaced", Font.BOLD, 18));
        g.setColor(new Color(220, 240, 255));
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? a.label : b.label;
        centerText(g, String.format("TIME %6.1fs   LEAD %s", raceTime, lead), 34);
        if (state == State.RACING && avalanche.phase != Avalanche.Phase.IDLE) {
            boolean on = Math.sin(time * 12) > 0;
            g.setFont(new Font("SansSerif", Font.BOLD, 30));
            String msg = avalanche.phase == Avalanche.Phase.WARNING
                    ? String.format("RUMBLE... AVALANCHE IN %.1f", Math.max(0, avalanche.timer)) : "AVALANCHE!";
            shadowText(g, msg, 84, on ? new Color(255, 90, 90) : new Color(255, 220, 220));
        }
    }

    private void panel(Graphics2D g, Sled s, int x) {
        g.setColor(new Color(5, 10, 40, 185));
        g.fillRoundRect(x, 8, 220, 80, 14, 14);
        g.setColor(s.body);
        g.fillRoundRect(x, 8, 8, 80, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(s.label + "  LAP " + Math.min(s.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (s.finished ? "  DONE" : ""), x + 16, 28);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, 45);
        g.drawString("BST", x + 16, 61);
        bar(g, x + 44, 37, 166, 9, s.health / 100.0, s.health > 50 ? new Color(110, 230, 170) : s.health > 25 ? Color.ORANGE : Color.RED);
        bar(g, x + 44, 53, 166, 9, s.boostFuel / 100.0, new Color(160, 220, 255));
        g.setColor(s.buried > 0 ? new Color(255, 160, 160) : s.inPowder ? new Color(200, 230, 255) : new Color(200, 210, 240));
        g.drawString(s.buried > 0 ? "BURIED - DIGGING OUT" : s.inPowder ? "DEEP POWDER" : "buried x" + s.burials, x + 16, 80);
    }

    private void bar(Graphics2D g, int x, int y, int w, int h, double f, Color c) {
        g.setColor(new Color(0, 0, 20, 200));
        g.fillRoundRect(x, y, w, h, 6, 6);
        g.setColor(c);
        g.fillRoundRect(x, y, (int) (w * Util.clamp(f, 0, 1)), h, 6, 6);
    }

    private void drawFinish(Graphics2D g, List<Sled> ss) {
        g.setColor(new Color(5, 10, 40, 175));
        g.fillRect(0, 0, W, H);
        Sled a = ss.get(0), b = ss.get(1);
        Sled win = (a.finished && b.finished) ? (a.finishTime <= b.finishTime ? a : b) : (a.finished ? a : b);
        g.setFont(new Font("SansSerif", Font.BOLD, 60));
        shadowText(g, "RACE OVER", H / 2 - 80, new Color(170, 240, 255));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, "WINNER: " + win.label + String.format("  (%.1fs)", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, "Burials  P1 " + a.burials + "  /  " + b.label + " " + b.burials, H / 2 + 24, new Color(200, 230, 255));
        shadowText(g, "R = rematch     M = menu", H / 2 + 64, new Color(220, 230, 255));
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
