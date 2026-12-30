import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame13 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Bobsled Ice Channel — Extreme Sports Racing #13");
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

    static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) clamp(a, 0, 255));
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
    double throttle;
    double steer;
    boolean boost;
}

class Particle {
    enum Kind { SPRAY, SPARK, GLOW, SMOKE, CONFETTI }

    double x, y, vx, vy, life, maxLife, size, growth;
    Color color;
    Kind kind;

    Particle(double x, double y, double vx, double vy, double life, double size, double growth, Color color, Kind kind) {
        this.x = x; this.y = y; this.vx = vx; this.vy = vy;
        this.life = life; this.maxLife = life;
        this.size = size; this.growth = growth;
        this.color = color; this.kind = kind;
    }

    boolean update(double dt) {
        x += vx * dt;
        y += vy * dt;
        double damp = kind == Kind.CONFETTI ? 0.985 : 0.95;
        vx *= damp;
        vy *= damp;
        if (kind == Kind.CONFETTI) vy += 30 * dt;
        size += growth * dt;
        life -= dt;
        return life > 0 && size > 0.2;
    }

    float alpha() {
        return (float) Util.clamp(life / maxLife, 0, 1);
    }
}

class ParticleSystem {
    private final List<Particle> particles = new ArrayList<>();
    private final Random rnd = new Random();

    synchronized void add(Particle p) {
        if (particles.size() < 1800) particles.add(p);
    }

    synchronized void update(double dt) {
        particles.removeIf(p -> !p.update(dt));
    }

    synchronized void burst(double x, double y, int count, double speed, Color c, Particle.Kind kind, double size) {
        for (int i = 0; i < count; i++) {
            double a = rnd.nextDouble() * Math.PI * 2;
            double sp = speed * (0.3 + rnd.nextDouble() * 0.7);
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.4 + rnd.nextDouble() * 0.6,
                    size * (0.6 + rnd.nextDouble() * 0.8), -size * 0.4, c, kind));
        }
    }

    synchronized void draw(Graphics2D g) {
        Composite old = g.getComposite();
        for (Particle p : particles) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha()));
            double s = Math.max(0.5, p.size);
            g.setColor(p.color);
            if (p.kind == Particle.Kind.GLOW) {
                g.fill(new Ellipse2D.Double(p.x - s, p.y - s, s * 2, s * 2));
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Double(p.x - s / 3, p.y - s / 3, s / 1.5, s / 1.5));
            } else if (p.kind == Particle.Kind.CONFETTI) {
                g.fill(new Rectangle2D.Double(p.x - s / 2, p.y - s / 4, s, s / 2));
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
    final double trackWidth, halfWidth;
    double[] perfectOffset;
    Track(double[][] ctrl, double trackWidth, int samples) {
        this.trackWidth = trackWidth;
        this.halfWidth = trackWidth / 2;
        centerline.addAll(resample(catmullRom(ctrl, 40), samples));
        int n = centerline.size();
        cumulativeLength = new double[n];
        for (int i = 1; i < n; i++) cumulativeLength[i] = cumulativeLength[i - 1] + centerline.get(i - 1).distance(centerline.get(i));
        totalLength = cumulativeLength[n - 1] + centerline.get(n - 1).distance(centerline.get(0));
        for (int i = 0; i < n; i++) {
            Point2D.Double prev = centerline.get((i - 1 + n) % n);
            Point2D.Double next = centerline.get((i + 1) % n);
            double tx = next.x - prev.x, ty = next.y - prev.y;
            double len = Math.max(1e-6, Math.hypot(tx, ty));
            normals.add(new Point2D.Double(-ty / len, tx / len));
        }
        buildPerfectLine();
    }
    static List<Point2D.Double> catmullRom(double[][] c, int perSeg) {
        List<Point2D.Double> out = new ArrayList<>();
        int m = c.length;
        for (int i = 0; i < m; i++) {
            double[] p0 = c[(i - 1 + m) % m], p1 = c[i], p2 = c[(i + 1) % m], p3 = c[(i + 2) % m];
            for (int s = 0; s < perSeg; s++) {
                double t = s / (double) perSeg, t2 = t * t, t3 = t2 * t;
                double x = 0.5 * (2 * p1[0] + (-p0[0] + p2[0]) * t + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2 + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3);
                double y = 0.5 * (2 * p1[1] + (-p0[1] + p2[1]) * t + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2 + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3);
                out.add(new Point2D.Double(x, y));
            }
        }
        return out;
    }
    static List<Point2D.Double> resample(List<Point2D.Double> pts, int count) {
        int m = pts.size();
        double[] cum = new double[m + 1];
        for (int i = 0; i < m; i++) cum[i + 1] = cum[i] + pts.get(i).distance(pts.get((i + 1) % m));
        double total = cum[m];
        List<Point2D.Double> out = new ArrayList<>();
        int seg = 0;
        for (int k = 0; k < count; k++) {
            double target = total * k / count;
            while (seg < m - 1 && cum[seg + 1] < target) seg++;
            Point2D.Double a = pts.get(seg), b = pts.get((seg + 1) % m);
            double segLen = Math.max(1e-9, cum[seg + 1] - cum[seg]);
            double t = (target - cum[seg]) / segLen;
            out.add(new Point2D.Double(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t));
        }
        return out;
    }
    private void buildPerfectLine() {
        int n = centerline.size();
        double[] curv = new double[n];
        for (int i = 0; i < n; i++) {
            Point2D.Double a = centerline.get((i - 3 + n) % n), b = centerline.get(i), c = centerline.get((i + 3) % n);
            double t1x = b.x - a.x, t1y = b.y - a.y, t2x = c.x - b.x, t2y = c.y - b.y;
            curv[i] = (t1x * t2y - t1y * t2x) / Math.max(1e-6, Math.hypot(t1x, t1y) * Math.hypot(t2x, t2y));
        }
        perfectOffset = new double[n];
        int win = 30;
        for (int i = 0; i < n; i++) {
            double sum = 0;
            for (int k = -win; k <= win; k++) sum += curv[(i + k + n) % n];
            perfectOffset[i] = Util.clamp(sum / (2 * win + 1) * 14, -0.55, 0.55) * halfWidth;
        }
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
    Point2D.Double startPosition(double lane) { return pointAtOffset(4, lane); }
    double startAngle() {
        Point2D.Double a = centerline.get(0), b = centerline.get(6);
        return Math.atan2(b.y - a.y, b.x - a.x);
    }
    double tangentAngle(int idx) {
        Point2D.Double nr = normals.get(idx);
        return Math.atan2(-nr.x, nr.y);
    }
    Path2D.Double offsetPath(double offset) {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < centerline.size(); i++) {
            Point2D.Double q = pointAtOffset(i, offset);
            if (i == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
        }
        p.closePath();
        return p;
    }
    Path2D.Double perfectPath() {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < centerline.size(); i++) {
            Point2D.Double q = pointAtOffset(i, perfectOffset[i]);
            if (i == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
        }
        p.closePath();
        return p;
    }
    Area surface() {
        Area a = new Area(offsetPath(halfWidth));
        Area b = new Area(offsetPath(-halfWidth));

        Rectangle2D ra = a.getBounds2D(), rb = b.getBounds2D();
        if (ra.getWidth() * ra.getHeight() >= rb.getWidth() * rb.getHeight()) { a.subtract(b); return a; }
        b.subtract(a);
        return b;
    }
}
class Sled {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, onLine, finished;
    double respawnTimer, spinTimer, wallFlash, lineGlow, finishTime = -1;
    int lap;
    double lastArcLen, unwrappedDistance;
    boolean justLapped;
    final Color body, trim;
    final String label;
    final ParticleSystem particles;
    private double sprayTimer;
    static final double MAX_SPEED = 470, MAX_REVERSE = -90, ACCEL = 250, BRAKE = 380;
    static final double FRICTION = 55, TURN_RATE = 2.5, GRIP = 1.9, BOOST_MULT = 1.4, RADIUS = 13;
    static final double LINE_BONUS = 1.16;

    Sled(double x, double y, double angle, Color body, Color trim, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.body = body; this.trim = trim; this.label = label; this.particles = ps;
    }
    void update(double dt, InputState in, Track track) {
        justLapped = false;
        wallFlash = Math.max(0, wallFlash - dt * 3);
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        int idx = track.nearestIndex(x, y);
        double off = track.lateralOffset(idx, x, y);
        onLine = Math.abs(off - track.perfectOffset[idx]) < 9 && speed > 80;
        lineGlow = Util.clamp(lineGlow + (onLine ? dt * 4 : -dt * 3), 0, 1);
        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 5 * dt;
            speed *= 0.985;
        } else {
            applyControls(dt, in);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double blend = Util.clamp(GRIP * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        idx = track.nearestIndex(x, y);
        bounceOffWalls(track, idx);
        double s = track.cumulativeLength[idx];
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;
        if (boosting) boostFuel = Math.max(0, boostFuel - 42 * dt);
        else boostFuel = Math.min(100, boostFuel + 13 * dt);
        emit(dt);
    }
    private void applyControls(double dt, InputState in) {
        boosting = in.boost && boostFuel > 5 && in.throttle > 0;
        double mult = (boosting ? BOOST_MULT : 1.0) * (onLine ? LINE_BONUS : 1.0);
        double top = MAX_SPEED * mult;
        if (in.throttle > 0.05) speed += ACCEL * mult * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.4) * dt;
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        if (speed > top) speed = Math.max(top, speed - 200 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.3, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }
    private void bounceOffWalls(Track track, int idx) {
        double off = track.lateralOffset(idx, x, y);
        double lim = track.halfWidth - RADIUS * 0.8;
        if (Math.abs(off) <= lim) return;
        double side = Math.signum(off);
        Point2D.Double nr = track.normals.get(idx);
        double push = off - side * lim;
        x -= nr.x * push;
        y -= nr.y * push;
        double vn = vx * nr.x + vy * nr.y;
        if (vn * side > 0) {
            vx -= 1.5 * vn * nr.x;
            vy -= 1.5 * vn * nr.y;
            double impact = Math.abs(vn);
            speed *= Util.clamp(1 - impact / 900.0, 0.72, 0.97);
            if (impact > 160) health -= (impact - 160) * 0.05;
            if (health <= 0) wreck();
            wallFlash = Util.clamp(impact / 200.0, 0.3, 1);
            double wx = x + nr.x * side * RADIUS, wy = y + nr.y * side * RADIUS;
            for (int i = 0; i < 6; i++) {
                particles.add(new Particle(wx, wy, -nr.x * side * (60 + Math.random() * 90) + (Math.random() - 0.5) * 80,
                        -nr.y * side * (60 + Math.random() * 90) + (Math.random() - 0.5) * 80,
                        0.35 + Math.random() * 0.3, 3 + Math.random() * 4, 6, new Color(220, 240, 255), Particle.Kind.SPRAY));
            }
        }
        double tan = track.tangentAngle(idx);
        if (Math.cos(angle - tan) < 0) tan += Math.PI;
        angle += Util.normalizeAngle(tan - angle) * 0.25;
    }
    private void emit(double dt) {
        sprayTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (spd < 40 || sprayTimer > 0) return;
        sprayTimer = 0.05;
        double slip = Math.abs(Util.normalizeAngle(Math.atan2(vy, vx) - angle));
        double rx = x - Math.cos(angle) * 18, ry = y - Math.sin(angle) * 18;
        int count = slip > 0.25 ? 3 : 1;
        for (int i = 0; i < count; i++) {
            particles.add(new Particle(rx + (Math.random() - 0.5) * 12, ry + (Math.random() - 0.5) * 12,
                    -vx * 0.1 + (Math.random() - 0.5) * 40, -vy * 0.1 + (Math.random() - 0.5) * 40,
                    0.5 + Math.random() * 0.4, 4 + Math.random() * 4, 9, new Color(230, 245, 255, 170), Particle.Kind.SPRAY));
        }
        if (boosting) particles.add(new Particle(rx, ry, -vx * 0.25, -vy * 0.25, 0.3, 7, 3, new Color(120, 220, 255), Particle.Kind.GLOW));
        if (onLine) particles.add(new Particle(x, y, (Math.random() - 0.5) * 30, (Math.random() - 0.5) * 30, 0.5, 4, -4, new Color(80, 255, 220), Particle.Kind.GLOW));
    }
    void damage(double amt) {
        if (!alive) return;
        health -= amt;
        if (health <= 0) wreck();
    }
    private void wreck() {
        health = 0;
        alive = false;
        respawnTimer = 2.0;
        particles.burst(x, y, 30, 220, new Color(230, 245, 255), Particle.Kind.SPRAY, 7);
        particles.burst(x, y, 12, 160, body, Particle.Kind.SPARK, 4);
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
    void draw(Graphics2D g, double time) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.setColor(new Color(0, 0, 20, 70));
        g.rotate(angle);
        g.fill(new RoundRectangle2D.Double(-20, -8, 46, 20, 16, 16));
        if (lineGlow > 0.01) {
            g.setColor(new Color(80, 255, 220, (int) (90 * lineGlow)));
            g.fill(new Ellipse2D.Double(-30, -16, 60, 32));
        }
        if (boosting) {
            g.setColor(new Color(120, 220, 255, 160));
            g.fill(new Ellipse2D.Double(-38, -6, 18, 12));
        }
        g.setColor(new Color(200, 205, 215));
        g.setStroke(new BasicStroke(2f));
        g.draw(new Line2D.Double(-22, -10, 20, -10));
        g.draw(new Line2D.Double(-22, 10, 20, 10));
        g.draw(new Arc2D.Double(14, -14, 10, 8, 270, 180, Arc2D.OPEN));
        g.draw(new Arc2D.Double(14, 6, 10, 8, 270, 180, Arc2D.OPEN));
        Path2D.Double shell = new Path2D.Double();
        shell.moveTo(-20, -9);
        shell.lineTo(8, -9);
        shell.curveTo(18, -9, 24, -5, 25, 0);
        shell.curveTo(24, 5, 18, 9, 8, 9);
        shell.lineTo(-20, 9);
        shell.closePath();
        g.setPaint(new GradientPaint(0, -9, body.brighter(), 0, 9, body.darker()));
        g.fill(shell);
        g.setColor(trim);
        g.fill(new Rectangle2D.Double(4, -9, 4, 18));
        g.fill(new Rectangle2D.Double(-20, -2, 24, 4));
        g.setColor(new Color(20, 20, 30));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(shell);
        g.setColor(new Color(25, 25, 35));
        g.fill(new RoundRectangle2D.Double(-16, -6, 20, 12, 6, 6));
        double bob = Math.sin(time * 9 + x * 0.05) * 0.6;
        g.setColor(trim);
        g.fill(new Ellipse2D.Double(-1 + bob, -5, 10, 10));
        g.fill(new Ellipse2D.Double(-14 + bob, -5, 10, 10));
        g.setColor(new Color(255, 255, 255, 160));
        g.fill(new Ellipse2D.Double(2 + bob, -4, 4, 3));
        g.fill(new Ellipse2D.Double(-11 + bob, -4, 4, 3));
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 8));
        g.drawString(label, 12, 3);
        g.setStroke(new BasicStroke(1f));
        g.setTransform(old);
        if (wallFlash > 0) {
            g.setColor(new Color(255, 255, 255, (int) (150 * wallFlash)));
            g.draw(new Ellipse2D.Double(x - 24, y - 24, 48, 48));
        }
        double hp = Util.clamp(health / 100.0, 0, 1);
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRect((int) x - 16, (int) y - 28, 32, 4);
        g.setColor(Util.mix(new Color(255, 60, 60), new Color(90, 230, 140), hp));
        g.fillRect((int) x - 16, (int) y - 28, (int) (32 * hp), 4);
    }
}
class AIDriver {
    private final Sled sled;
    private final Track track;
    private double boostCooldown;
    AIDriver(Sled sled, Track track) { this.sled = sled; this.track = track; }
    InputState think(double dt) {
        InputState in = new InputState();
        int n = track.centerline.size();
        int idx = track.nearestIndex(sled.x, sled.y);
        int look = 20 + (int) (Math.max(0, sled.speed) / 40);
        int ti = (idx + look) % n;
        Point2D.Double target = track.pointAtOffset(ti, track.perfectOffset[ti]);
        double desired = Math.atan2(target.y - sled.y, target.x - sled.x);
        double velAng = Math.hypot(sled.vx, sled.vy) > 30 ? Math.atan2(sled.vy, sled.vx) : sled.angle;
        double diff = Util.normalizeAngle(desired - sled.angle) * 0.6 + Util.normalizeAngle(desired - velAng) * 0.6;
        in.steer = Util.clamp(diff * 2.0, -1, 1);
        double ahead = Math.abs(track.perfectOffset[(idx + 60) % n]) / track.halfWidth;
        double facing = Math.abs(Util.normalizeAngle(desired - sled.angle));
        if (facing > 1.6) {
            in.steer = Util.normalizeAngle(desired - sled.angle) > 0 ? 1 : -1;
            in.throttle = 0.6;
        } else if (Math.abs(diff) > 0.8 || (ahead > 0.4 && sled.speed > 400)) {
            in.throttle = sled.speed > 300 ? -0.3 : 0;
        } else {
            in.throttle = 0.92;
        }
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.15 && ahead < 0.2 && boostCooldown <= 0 && Math.random() < 0.02) {
            in.boost = true;
            boostCooldown = 1.0;
        }
        if (boostCooldown > 0.4) in.boost = true;
        return in;
    }
}
class Floodlight {
    final double x, y, lx, ly, phase;
    Floodlight(double x, double y, double lx, double ly, double phase) {
        this.x = x; this.y = y; this.lx = lx; this.ly = ly; this.phase = phase;
    }
}
class GamePanel extends JPanel implements Runnable, KeyListener {
    static final int W = 1280, H = 720;
    static final int TOTAL_LAPS = 3;

    enum State { MENU, COUNTDOWN, RACING, FINISHED }
    private final Object lock = new Object();
    State state = State.MENU;
    private boolean vsAI = true;
    private Thread thread;
    private volatile boolean running = true;
    private final Set<Integer> keys = ConcurrentHashMap.newKeySet();
    Track track;
    final List<Sled> sleds = new ArrayList<>();
    private ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private final List<Floodlight> lights = new ArrayList<>();
    private final double[][] snow = new double[220][5];
    private BufferedImage staticLayer;
    private final BufferedImage frame = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private Path2D.Double perfectPath;
    private double countdown, raceTime, time, firstFinish = -1;
    private final Random rnd = new Random(13);
    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        buildWorld();
    }
    private void buildWorld() {
        double[][] ctrl = {
                {260, 610}, {520, 622}, {800, 608}, {1040, 596}, {1170, 525}, {1185, 400},
                {1095, 322}, {945, 345}, {800, 420}, {665, 405}, {565, 300}, {520, 190},
                {400, 135}, {250, 160}, {140, 262}, {120, 400}, {160, 528}
        };
        track = new Track(ctrl, 68, 720);
        perfectPath = track.perfectPath();
        int n = track.centerline.size();
        for (int i = 0; i < n; i += n / 12) {
            double side = (i / (n / 12)) % 2 == 0 ? 1 : -1;
            Point2D.Double pole = track.pointAtOffset(i, side * (track.halfWidth + 48));
            if (track.distanceFromCenterline(pole.x, pole.y) < track.halfWidth + 30) {
                side = -side;
                pole = track.pointAtOffset(i, side * (track.halfWidth + 48));
                if (track.distanceFromCenterline(pole.x, pole.y) < track.halfWidth + 30) continue;
            }
            Point2D.Double pool = track.pointAtOffset(i, side * 10);
            lights.add(new Floodlight(pole.x, pole.y, pool.x, pool.y, rnd.nextDouble() * 6));
        }
        for (double[] f : snow) {
            f[0] = rnd.nextDouble() * W; f[1] = rnd.nextDouble() * H;
            f[4] = rnd.nextDouble();
            f[2] = 20 + f[4] * 60; f[3] = 1 + f[4] * 3;
        }
        staticLayer = renderStatic();
    }
    private BufferedImage renderStatic() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(18, 26, 52), 0, H, new Color(34, 48, 80)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(5);
        for (int i = 0; i < 260; i++) {
            double x = r.nextDouble() * W, y = r.nextDouble() * H, w = 30 + r.nextDouble() * 120;
            g.setColor(new Color(150, 175, 220, 10 + r.nextInt(18)));
            g.fill(new Ellipse2D.Double(x, y, w, w * 0.35));
        }
        for (int i = 0; i < 90; i++) {
            double x = r.nextDouble() * W, y = 70 + r.nextDouble() * (H - 70);
            if (track.distanceFromCenterline(x, y) < track.halfWidth + 40) continue;
            double s = 12 + r.nextDouble() * 16;
            g.setColor(new Color(0, 0, 10, 80));
            g.fill(new Ellipse2D.Double(x - s + 6, y - s + 8, s * 2, s * 2));
            for (int k = 3; k >= 1; k--) {
                double rr = s * k / 3.0;
                g.setColor(Util.mix(new Color(16, 50, 46), new Color(40, 86, 74), 1 - k / 3.0));
                Path2D.Double star = new Path2D.Double();
                for (int j = 0; j < 16; j++) {
                    double a = j * Math.PI / 8;
                    double rad = (j % 2 == 0) ? rr : rr * 0.7;
                    double px = x + Math.cos(a) * rad, py = y + Math.sin(a) * rad;
                    if (j == 0) star.moveTo(px, py); else star.lineTo(px, py);
                }
                star.closePath();
                g.fill(star);
            }
            g.setColor(new Color(220, 235, 255, 150));
            g.fill(new Ellipse2D.Double(x - s * 0.35, y - s * 0.45, s * 0.5, s * 0.4));
        }
        g.setColor(new Color(200, 215, 240, 90));
        g.setStroke(new BasicStroke((float) (track.trackWidth + 34), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(track.offsetPath(0));
        g.setColor(new Color(235, 242, 255));
        g.setStroke(new BasicStroke((float) (track.trackWidth + 16), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(track.offsetPath(0));
        Area surface = track.surface();
        g.setColor(new Color(150, 188, 222));
        g.fill(surface);
        for (int k = 0; k < 8; k++) {
            float w = (float) (track.trackWidth - k * 6);
            g.setColor(new Color(110 + k * 8, 150 + k * 8, 200 + k * 5));
            g.setStroke(new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(track.offsetPath(0));
        }
        g.setStroke(new BasicStroke(1f));
        for (int k = -3; k <= 3; k++) {
            g.setColor(new Color(240, 250, 255, 40));
            g.draw(track.offsetPath(k * 7 + 2));
        }
        g.setStroke(new BasicStroke(3f));
        g.setColor(new Color(250, 252, 255));
        g.draw(track.offsetPath(track.halfWidth));
        g.draw(track.offsetPath(-track.halfWidth));
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(60, 90, 140));
        g.draw(track.offsetPath(track.halfWidth + 2));
        g.draw(track.offsetPath(-track.halfWidth - 2));
        int n = track.centerline.size();
        Color[] boards = {new Color(200, 40, 60), new Color(30, 90, 200), new Color(240, 200, 40)};
        g.setFont(new Font("SansSerif", Font.BOLD, 9));
        for (int i = 30, k = 0; i < n; i += 60, k++) {
            for (double side : new double[]{1, -1}) {
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 13));
                if (track.distanceFromCenterline(p.x, p.y) < track.halfWidth + 8) continue;
                AffineTransform old = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(track.tangentAngle(i));
                g.setColor(boards[k % 3]);
                g.fillRect(-18, -4, 36, 8);
                g.setColor(Color.WHITE);
                g.drawString(k % 2 == 0 ? "ICE" : "BOB", -9, 3);
                g.setTransform(old);
            }
        }
        Point2D.Double a = track.pointAtOffset(0, track.halfWidth), b = track.pointAtOffset(0, -track.halfWidth);
        int sq = 8;
        for (int i = 0; i < sq; i++) {
            for (int row = 0; row < 2; row++) {
                double t = i / (double) sq;
                Point2D.Double nr = track.normals.get(0);
                double tx = nr.y, ty = -nr.x;
                double px = b.x + (a.x - b.x) * t + tx * row * 6, py = b.y + (a.y - b.y) * t + ty * row * 6;
                g.setColor((i + row) % 2 == 0 ? Color.WHITE : new Color(20, 20, 30));
                g.fill(new Rectangle2D.Double(px - 4, py - 4, 8.5, 8.5));
            }
        }
        g.dispose();
        return img;
    }
    private void setupRace() {
        sleds.clear();
        particles = new ParticleSystem();
        double ang = track.startAngle();
        Point2D.Double p1 = track.startPosition(-14), p2 = track.startPosition(14);
        Sled s1 = new Sled(p1.x, p1.y, ang, new Color(220, 40, 60), new Color(250, 250, 255), "1", particles);
        Sled s2 = new Sled(p2.x, p2.y, ang, new Color(30, 110, 230), new Color(255, 210, 40), vsAI ? "AI" : "2", particles);
        s1.lastArcLen = track.progress(s1.x, s1.y);
        s2.lastArcLen = track.progress(s2.x, s2.y);
        sleds.add(s1);
        sleds.add(s2);
        ai = vsAI ? new AIDriver(s2, track) : null;
        countdown = 3.999;
        raceTime = 0;
        firstFinish = -1;
        state = State.COUNTDOWN;
    }
    public void start() {
        thread = new Thread(this, "bobsled-loop");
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
        for (double[] f : snow) {
            f[1] += f[2] * dt;
            f[0] += (Math.sin(time * 0.7 + f[4] * 10) * 12 + 18 * f[4]) * dt;
            if (f[1] > H + 5) { f[1] = -5; f[0] = rnd.nextDouble() * W; }
            if (f[0] > W + 5) f[0] = -5;
        }
        switch (state) {
            case COUNTDOWN:
                countdown -= dt;
                if (countdown <= 0) state = State.RACING;
                break;
            case RACING:
                updateRace(dt);
                break;
            default:
                break;
        }
        particles.update(dt);
    }
    private void updateRace(double dt) {
        raceTime += dt;
        Sled a = sleds.get(0), b = sleds.get(1);
        InputState i1 = new InputState();
        i1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        i1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        i1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState i2;
        if (vsAI) {
            i2 = ai.think(dt);
        } else {
            i2 = new InputState();
            i2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            i2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            i2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        if (!a.finished) a.update(dt, i1, track); else coast(a, dt);
        if (!b.finished) b.update(dt, i2, track); else coast(b, dt);
        collide(a, b);
        for (Sled s : sleds) {
            if (s.justLapped) {
                Point2D.Double p = track.centerline.get(0);
                particles.burst(p.x, p.y, 40, 200, new Color(120, 230, 255), Particle.Kind.CONFETTI, 5);
                particles.burst(p.x, p.y, 30, 160, new Color(255, 255, 255), Particle.Kind.CONFETTI, 4);
            }
            if (!s.finished && s.lap >= TOTAL_LAPS) {
                s.finished = true;
                s.finishTime = raceTime;
                if (firstFinish < 0) firstFinish = raceTime;
            }
        }
        if ((a.finished && b.finished) || (firstFinish > 0 && raceTime - firstFinish > 10)) state = State.FINISHED;
    }
    private void coast(Sled s, double dt) {
        s.speed *= 0.97;
        s.vx *= 0.97;
        s.vy *= 0.97;
        s.boosting = false;
    }
    private void collide(Sled a, Sled b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = Sled.RADIUS * 2;
        if (d >= min || d < 1e-4) return;
        double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
        a.x -= nx * ov; a.y -= ny * ov;
        b.x += nx * ov; b.y += ny * ov;
        double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
        double avx = a.vx, avy = a.vy;
        a.vx = a.vx * 0.4 + b.vx * 0.6; a.vy = a.vy * 0.4 + b.vy * 0.6;
        b.vx = b.vx * 0.4 + avx * 0.6; b.vy = b.vy * 0.4 + avy * 0.6;
        double dmg = Math.max(0, rel - 70) * 0.04;
        a.damage(dmg);
        b.damage(dmg);
        if (rel > 150) { a.spinOut(0.35); b.spinOut(0.35); }
        particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 8, 140, new Color(255, 230, 160), Particle.Kind.SPARK, 3);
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
        g.drawImage(staticLayer, 0, 0, null);
        drawFarSnow(g);
        drawPerfectLine(g);
        drawLightPools(g);
        particles.draw(g);
        for (Sled s : sleds) s.draw(g, time);
        drawPoles(g);
        drawNearSnow(g);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(W / 2.0, H / 2.0), W * 0.75f,
                new float[]{0.55f, 1f}, new Color[]{new Color(0, 0, 0, 0), new Color(0, 0, 20, 150)}));
        g.fillRect(0, 0, W, H);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }
    private void drawPerfectLine(Graphics2D g) {
        double pulse = 0.75 + 0.25 * Math.sin(time * 3);
        g.setStroke(new BasicStroke(12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(60, 255, 210, (int) (28 * pulse)));
        g.draw(perfectPath);
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(90, 255, 220, (int) (70 * pulse)));
        g.draw(perfectPath);
        g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10f, new float[]{18f, 10f}, (float) (28 - (time * 90) % 28)));
        g.setColor(new Color(200, 255, 245, (int) (200 * pulse)));
        g.draw(perfectPath);
        g.setStroke(new BasicStroke(1f));
        int n = track.centerline.size();
        for (int k = 0; k < 6; k++) {
            int i = (int) ((time * 60 + k * n / 6.0) % n);
            Point2D.Double p = track.pointAtOffset(i, track.perfectOffset[i]);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(p.x, p.y), 14f, new float[]{0f, 1f},
                    new Color[]{new Color(200, 255, 245, 200), new Color(60, 255, 210, 0)}));
            g.fill(new Ellipse2D.Double(p.x - 14, p.y - 14, 28, 28));
        }
    }
    private void drawLightPools(Graphics2D g) {
        for (Floodlight l : lights) {
            double flick = 0.85 + 0.15 * Math.sin(time * 7 + l.phase) * Math.sin(time * 2.3 + l.phase * 2);
            float r = 150;
            g.setPaint(new RadialGradientPaint(new Point2D.Double(l.lx, l.ly), r, new float[]{0f, 0.5f, 1f},
                    new Color[]{new Color(255, 250, 230, (int) (70 * flick)), new Color(200, 220, 255, (int) (30 * flick)), new Color(200, 220, 255, 0)}));
            g.fill(new Ellipse2D.Double(l.lx - r, l.ly - r, r * 2, r * 2));
        }
    }
    private void drawPoles(Graphics2D g) {
        for (Floodlight l : lights) {
            double flick = 0.8 + 0.2 * Math.sin(time * 7 + l.phase);
            g.setColor(new Color(30, 34, 44));
            g.fill(new Ellipse2D.Double(l.x - 6, l.y - 6, 12, 12));
            g.setColor(new Color(255, 250, 220));
            g.fill(new Ellipse2D.Double(l.x - 3.5, l.y - 3.5, 7, 7));
            g.setPaint(new RadialGradientPaint(new Point2D.Double(l.x, l.y), 26f, new float[]{0f, 1f},
                    new Color[]{new Color(255, 250, 220, (int) (150 * flick)), new Color(255, 250, 220, 0)}));
            g.fill(new Ellipse2D.Double(l.x - 26, l.y - 26, 52, 52));
            g.setColor(new Color(255, 255, 240, (int) (110 * flick)));
            g.draw(new Line2D.Double(l.x - 16, l.y, l.x + 16, l.y));
            g.draw(new Line2D.Double(l.x, l.y - 16, l.x, l.y + 16));
        }
    }
    private void drawFarSnow(Graphics2D g) {
        g.setColor(new Color(220, 230, 255, 110));
        for (double[] f : snow) if (f[4] < 0.5) g.fill(new Ellipse2D.Double(f[0], f[1], f[3], f[3]));
    }
    private void drawNearSnow(Graphics2D g) {
        g.setColor(new Color(245, 250, 255, 200));
        for (double[] f : snow) if (f[4] >= 0.5) g.fill(new Ellipse2D.Double(f[0], f[1], f[3], f[3]));
    }
    private void centerText(Graphics2D g, String s, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }
    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(0, 0, 0, 160));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }
    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(5, 10, 30, 170));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD, 64));
        double glow = 0.5 + 0.5 * Math.sin(time * 2);
        shadowText(g, "BOBSLED ICE CHANNEL", 200, Util.mix(new Color(160, 230, 255), Color.WHITE, glow));
        g.setFont(new Font("SansSerif", Font.PLAIN, 20));
        shadowText(g, "Extreme Sports Racing #13  ·  Night Floodlight Edition", 245, new Color(140, 255, 220));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        shadowText(g, "[1] Two Players        [2] vs Computer", 340, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D + SPACE push-boost     P2: Arrows + ENTER push-boost", 395, new Color(210, 225, 255));
        shadowText(g, "Ice has almost no grip. Banked walls bounce you back but bleed speed.", 440, new Color(210, 225, 255));
        shadowText(g, "Ride the glowing PERFECT LINE for a speed bonus.  3 laps.  ESC quits.", 468, new Color(140, 255, 220));
    }
    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD, 110));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        double frac = countdown - Math.floor(countdown);
        shadowText(g, txt, H / 2 + 30, Util.mix(new Color(255, 255, 255), new Color(120, 230, 255), 1 - frac));
    }
    private void drawHud(Graphics2D g) {
        if (sleds.size() < 2) return;
        Sled a = sleds.get(0), b = sleds.get(1);
        drawPanel(g, a, 16, "P1");
        drawPanel(g, b, W - 236, vsAI ? "CPU" : "P2");
        g.setColor(new Color(10, 16, 40, 170));
        g.fillRoundRect(W / 2 - 150, 10, 300, 52, 16, 16);
        g.setColor(new Color(140, 220, 255));
        g.drawRoundRect(W / 2 - 150, 10, 300, 52, 16, 16);
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        g.setColor(Color.WHITE);
        centerText(g, String.format("%02d:%05.2f", (int) (raceTime / 60), raceTime % 60), 36);
        g.setFont(new Font("Monospaced", Font.PLAIN, 13));
        g.setColor(new Color(160, 220, 255));
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? "P1" : (vsAI ? "CPU" : "P2");
        centerText(g, "LEADER " + lead, 54);
    }
    private void drawPanel(Graphics2D g, Sled s, int x, String tag) {
        g.setColor(new Color(10, 16, 40, 170));
        g.fillRoundRect(x, 10, 220, 74, 14, 14);
        g.setColor(s.body);
        g.fillRoundRect(x, 10, 8, 74, 8, 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        String lapTxt = s.finished ? "DONE " + String.format("%.2fs", s.finishTime) : "LAP " + Math.min(s.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(tag + "  " + lapTxt, x + 16, 30);
        g.setFont(new Font("Monospaced", Font.PLAIN, 12));
        g.drawString(String.format("%3d km/h", (int) (Math.hypot(s.vx, s.vy) * 0.3)), x + 150, 30);
        g.setColor(new Color(40, 40, 60));
        g.fillRect(x + 16, 40, 190, 8);
        g.fillRect(x + 16, 54, 190, 8);
        double hp = Util.clamp(s.health / 100, 0, 1);
        g.setColor(Util.mix(new Color(255, 60, 60), new Color(90, 230, 140), hp));
        g.fillRect(x + 16, 40, (int) (190 * hp), 8);
        g.setColor(new Color(110, 200, 255));
        g.fillRect(x + 16, 54, (int) (190 * Util.clamp(s.boostFuel / 100, 0, 1)), 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 11));
        if (s.onLine) {
            g.setColor(new Color(80, 255, 220));
            g.drawString("PERFECT LINE +16%", x + 16, 78);
        } else if (!s.alive) {
            g.setColor(new Color(255, 120, 120));
            g.drawString("CRASHED - resetting", x + 16, 78);
        } else {
            g.setColor(new Color(150, 160, 190));
            g.drawString("HEALTH / PUSH", x + 16, 78);
        }
    }
    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(5, 10, 30, 170));
        g.fillRect(0, 0, W, H);
        Sled a = sleds.get(0), b = sleds.get(1);
        String winner;
        if (a.finished && (!b.finished || a.finishTime <= b.finishTime)) winner = "PLAYER 1";
        else if (b.finished) winner = vsAI ? "COMPUTER" : "PLAYER 2";
        else winner = "NOBODY";
        g.setFont(new Font("SansSerif", Font.BOLD, 60));
        shadowText(g, "FINISH!", H / 2 - 80, new Color(160, 230, 255));
        g.setFont(new Font("SansSerif", Font.BOLD, 32));
        shadowText(g, "WINNER: " + winner, H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, String.format("P1 %s   |   %s %s", a.finished ? String.format("%.2fs", a.finishTime) : "DNF",
                vsAI ? "CPU" : "P2", b.finished ? String.format("%.2fs", b.finishTime) : "DNF"), H / 2 + 25, new Color(200, 220, 255));
        shadowText(g, "R = rematch    M = menu    ESC = quit", H / 2 + 70, new Color(140, 255, 220));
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
                else if (code == KeyEvent.VK_M) { state = State.MENU; sleds.clear(); }
            }
        }
        if (code == KeyEvent.VK_ESCAPE) System.exit(0);
    }
    @Override
    public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }
    @Override
    public void keyTyped(KeyEvent e) {}
}
