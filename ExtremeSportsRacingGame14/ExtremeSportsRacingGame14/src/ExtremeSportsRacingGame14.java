import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame14 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Sahara Dune Buggy — Extreme Sports Racing #14");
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

    static Color mix(Color a, Color b, double t) {
        t = clamp(t, 0, 1);
        return new Color(
                (int) (a.getRed() + (b.getRed() - a.getRed()) * t),
                (int) (a.getGreen() + (b.getGreen() - a.getGreen()) * t),
                (int) (a.getBlue() + (b.getBlue() - a.getBlue()) * t));
    }
}

class InputState {
    double throttle, steer;
    boolean boost;
}

class Particle {
    enum Kind { DUST, SAND, FLAME, SPARK }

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
        vx *= 0.96;
        vy *= 0.96;
        size += growth * dt;
        life -= dt;
        return life > 0 && size > 0.2;
    }

    float alpha() { return (float) Util.clamp(life / maxLife, 0, 1); }
}

class ParticleSystem {
    private final List<Particle> particles = new ArrayList<>();
    private final Random rnd = new Random();

    synchronized void add(Particle p) {
        if (particles.size() < 2000) particles.add(p);
    }

    synchronized void update(double dt) {
        particles.removeIf(p -> !p.update(dt));
    }

    synchronized void burst(double x, double y, int count, double speed, Color c, Particle.Kind kind, double size) {
        for (int i = 0; i < count; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, sp = speed * (0.3 + rnd.nextDouble() * 0.7);
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.5 + rnd.nextDouble() * 0.7,
                    size * (0.6 + rnd.nextDouble() * 0.8), size * 0.8, c, kind));
        }
    }

    synchronized void draw(Graphics2D g) {
        Composite old = g.getComposite();
        for (Particle p : particles) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha() * (p.kind == Particle.Kind.DUST ? 0.55f : 1f)));
            g.setColor(p.color);
            double s = Math.max(0.5, p.size);
            if (p.kind == Particle.Kind.SAND) g.fill(new Rectangle2D.Double(p.x, p.y, s, s * 0.5));
            else g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
        }
        g.setComposite(old);
    }
}

class DuneField {
    private final double[][] dunes;
    DuneField() {
        dunes = new double[][]{
                {300, 260, 1.00, 260, 95, 0.35},
                {900, 230, 0.90, 240, 90, -0.25},
                {1120, 480, 1.05, 220, 100, 1.30},
                {640, 640, 0.95, 300, 95, 0.10},
                {170, 540, 0.85, 200, 90, 1.10},
                {640, 410, 0.70, 160, 120, 0.80},
                {460, 470, -0.35, 140, 140, 0},
                {840, 420, -0.30, 150, 120, 0},
        };
    }
    double h(double x, double y) {
        double sum = 0.25;
        for (double[] d : dunes) {
            double dx = x - d[0], dy = y - d[1];
            double c = Math.cos(d[5]), s = Math.sin(d[5]);
            double u = dx * c + dy * s, v = -dx * s + dy * c;
            sum += d[2] * Math.exp(-(u * u) / (2 * d[3] * d[3]) - (v * v) / (2 * d[4] * d[4]));
        }
        return sum;
    }
    double[] grad(double x, double y) {
        double e = 2;
        return new double[]{(h(x + e, y) - h(x - e, y)) / (2 * e), (h(x, y + e) - h(x, y - e)) / (2 * e)};
    }
}
class Track {
    final List<Point2D.Double> centerline = new ArrayList<>();
    final List<Point2D.Double> normals = new ArrayList<>();
    double[] cumulativeLength;
    double totalLength;
    final double trackWidth, halfWidth, cx, cy;
    Track(double cx, double cy, double a, double b, double exponent, double trackWidth, int samples) {
        this.cx = cx; this.cy = cy;
        this.trackWidth = trackWidth;
        this.halfWidth = trackWidth / 2;
        List<Point2D.Double> raw = new ArrayList<>();
        int dense = 3000;
        for (int i = 0; i < dense; i++) {
            double t = 2 * Math.PI * i / dense;
            double ct = Math.cos(t), st = Math.sin(t);
            raw.add(new Point2D.Double(cx + Math.signum(ct) * Math.pow(Math.abs(ct), 2.0 / exponent) * a,
                    cy + Math.signum(st) * Math.pow(Math.abs(st), 2.0 / exponent) * b));
        }
        int startIdx = dense / 4;
        List<Point2D.Double> rot = new ArrayList<>();
        for (int i = 0; i < dense; i++) rot.add(raw.get((startIdx - i + dense) % dense));
        centerline.addAll(resample(rot, samples));
        int n = centerline.size();
        cumulativeLength = new double[n];
        for (int i = 1; i < n; i++) cumulativeLength[i] = cumulativeLength[i - 1] + centerline.get(i - 1).distance(centerline.get(i));
        totalLength = cumulativeLength[n - 1] + centerline.get(n - 1).distance(centerline.get(0));
        for (int i = 0; i < n; i++) {
            Point2D.Double prev = centerline.get((i - 1 + n) % n), next = centerline.get((i + 1) % n);
            double tx = next.x - prev.x, ty = next.y - prev.y, len = Math.max(1e-6, Math.hypot(tx, ty));
            normals.add(new Point2D.Double(-ty / len, tx / len));
        }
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
            Point2D.Double p = pts.get(seg), q = pts.get((seg + 1) % m);
            double t = (target - cum[seg]) / Math.max(1e-9, cum[seg + 1] - cum[seg]);
            out.add(new Point2D.Double(p.x + (q.x - p.x) * t, p.y + (q.y - p.y) * t));
        }
        return out;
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
    Point2D.Double pointAtOffset(int index, double offset) {
        int n = centerline.size();
        index = ((index % n) + n) % n;
        Point2D.Double p = centerline.get(index), nr = normals.get(index);
        return new Point2D.Double(p.x + nr.x * offset, p.y + nr.y * offset);
    }
    double tangentAngle(int idx) {
        Point2D.Double nr = normals.get(((idx % normals.size()) + normals.size()) % normals.size());
        return Math.atan2(-nr.x, nr.y);
    }
    Point2D.Double startPosition(double lane) { return pointAtOffset(4, lane); }
    double startAngle() { return tangentAngle(0); }
    Path2D.Double offsetPath(double offset) {
        Path2D.Double p = new Path2D.Double();
        for (int i = 0; i < centerline.size(); i++) {
            Point2D.Double q = pointAtOffset(i, offset);
            if (i == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
        }
        p.closePath();
        return p;
    }
}
class Buggy {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped;
    double respawnTimer, spinTimer, finishTime = -1;
    int lap;
    double lastArcLen, unwrappedDistance;
    double slopeAlong;
    double suspension, suspVel, wheelSpin;
    final Color body, trim;
    final String label;
    final ParticleSystem particles;
    private double dustTimer;
    static final double MAX_SPEED = 400, MAX_REVERSE = -150, ACCEL = 290, BRAKE = 520;
    static final double FRICTION = 140, TURN_RATE = 3.0, GRIP = 6.0, BOOST_MULT = 1.35, RADIUS = 16;
    static final double SLOPE_GAIN = 30000;
    Buggy(double x, double y, double angle, Color body, Color trim, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.body = body; this.trim = trim; this.label = label; this.particles = ps;
    }
    void update(double dt, InputState in, Track track, DuneField dunes) {
        justLapped = false;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        boolean onTrack = track.distanceFromCenterline(x, y) < track.halfWidth;
        double[] gr = dunes.grad(x, y);
        slopeAlong = -(gr[0] * Math.cos(angle) + gr[1] * Math.sin(angle));
        if (spinTimer > 0) {
            spinTimer -= dt;
            angle += 6 * dt;
            speed *= 0.97;
        } else {
            applyControls(dt, in, onTrack);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = Math.max(2.5, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 2.5) * (onTrack ? 1 : 0.7);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        double cxp = Util.clamp(x, 12, GamePanel.W - 12), cyp = Util.clamp(y, 112, GamePanel.H - 12);
        if (cxp != x || cyp != y) { speed *= 0.9; vx *= 0.9; vy *= 0.9; }
        x = cxp;
        y = cyp;
        double bumpForce = Math.abs(slopeAlong) * Math.abs(speed) * 30 + (onTrack ? 0 : Math.random() * Math.abs(speed) * 0.08);
        suspVel += (-suspension * 120 - suspVel * 9 + (Math.random() - 0.5) * bumpForce) * dt;
        suspension = Util.clamp(suspension + suspVel * dt, -3, 3);
        wheelSpin += speed * dt * 0.15;
        double s = track.progress(x, y);
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;
        if (boosting) boostFuel = Math.max(0, boostFuel - 40 * dt);
        else boostFuel = Math.min(100, boostFuel + 14 * dt);
        emit(dt, onTrack);
    }
    private void applyControls(double dt, InputState in, boolean onTrack) {
        boosting = in.boost && boostFuel > 5 && in.throttle > 0;

        double slopeMul = Util.clamp(1 + slopeAlong * 60, 0.65, 1.22);
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1) * (onTrack ? 1 : 0.6) * slopeMul;
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.6) * dt;
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        speed += Util.clamp(slopeAlong * SLOPE_GAIN, -170, 170) * dt * (speed >= 0 ? 1 : -1);
        top = Math.min(top, 560);
        if (speed > top) speed = Math.max(top, speed - 320 * dt);
        if (!onTrack && speed > 0) speed = Math.max(0, speed - 120 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }
    private void emit(double dt, boolean onTrack) {
        dustTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (spd < 30 || dustTimer > 0) return;
        dustTimer = onTrack ? 0.05 : 0.025;
        double rx = x - Math.cos(angle) * 18, ry = y - Math.sin(angle) * 18;
        for (int i = 0; i < (onTrack ? 2 : 4); i++) {
            particles.add(new Particle(rx + (Math.random() - 0.5) * 18, ry + (Math.random() - 0.5) * 18,
                    -vx * 0.2 + (Math.random() - 0.5) * 50, -vy * 0.2 + (Math.random() - 0.5) * 50,
                    0.6 + Math.random() * 0.6, 6 + Math.random() * 6, 18, new Color(232, 196, 130), Particle.Kind.DUST));
        }
        if (boosting) {
            particles.add(new Particle(rx, ry, -vx * 0.3, -vy * 0.3, 0.25, 9, -10, new Color(255, 150, 40), Particle.Kind.FLAME));
            particles.add(new Particle(rx, ry, -vx * 0.2, -vy * 0.2, 0.18, 5, -8, new Color(255, 240, 160), Particle.Kind.FLAME));
        }
    }
    void damage(double amt) {
        if (!alive) return;
        health -= amt;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.2;
            particles.burst(x, y, 30, 200, new Color(210, 170, 110), Particle.Kind.DUST, 10);
            particles.burst(x, y, 16, 220, new Color(255, 140, 40), Particle.Kind.SPARK, 4);
        }
    }
    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = vx = vy = 0;
        spinTimer = 0;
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
        g.rotate(angle);
        g.setColor(new Color(90, 50, 20, 70));
        g.fill(new RoundRectangle2D.Double(-20 + 4, -15 + 5, 42, 30, 10, 10));
        if (boosting) {
            g.setColor(new Color(255, 160, 50, 190));
            g.fill(new Ellipse2D.Double(-36, -5, 16, 10));
        }
        drawWheel(g, -12, -15, 14, 8);
        drawWheel(g, -12, 15, 14, 8);
        drawWheel(g, 13, -13, 10, 6);
        drawWheel(g, 13, 13, 10, 6);
        double lift = suspension;
        g.translate(lift * 0.4, 0);
        g.setColor(body.darker());
        g.fill(new RoundRectangle2D.Double(-18, -9, 36, 18, 8, 8));
        g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(body);
        g.draw(new RoundRectangle2D.Double(-16, -10, 32, 20, 8, 8));
        g.draw(new Line2D.Double(-14, -10, 8, 10));
        g.draw(new Line2D.Double(-14, 10, 8, -10));
        g.draw(new Line2D.Double(16, -6, 22, -3));
        g.draw(new Line2D.Double(16, 6, 22, 3));
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(70, 70, 76));
        g.fill(new Rectangle2D.Double(-22, -6, 6, 12));
        g.setColor(new Color(30, 28, 26));
        g.fill(new Ellipse2D.Double(-26, -5, 8, 10));
        g.setColor(trim);
        g.fill(new Ellipse2D.Double(-6, -6, 12, 12));
        g.setColor(new Color(40, 40, 60));
        g.fill(new Arc2D.Double(-6, -6, 12, 12, -60, 120, Arc2D.PIE));
        g.setColor(new Color(255, 245, 200));
        g.fill(new Ellipse2D.Double(18, -6, 4, 4));
        g.fill(new Ellipse2D.Double(18, 2, 4, 4));
        double wave = Math.sin(time * 12 + x * 0.02) * 3;
        g.setColor(new Color(40, 40, 40));
        g.draw(new Line2D.Double(-18, 9, -30, 12 + wave * 0.3));
        Path2D.Double flag = new Path2D.Double();
        flag.moveTo(-30, 12 + wave * 0.3);
        flag.lineTo(-38, 10 + wave);
        flag.lineTo(-37, 16 + wave);
        flag.closePath();
        g.setColor(trim);
        g.fill(flag);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 8));
        g.drawString(label, 7, 3);
        g.setTransform(old);
        double hp = Util.clamp(health / 100, 0, 1);
        g.setColor(new Color(0, 0, 0, 120));
        g.fillRect((int) x - 16, (int) y - 30, 32, 4);
        g.setColor(Util.mix(new Color(220, 50, 40), new Color(110, 200, 80), hp));
        g.fillRect((int) x - 16, (int) y - 30, (int) (32 * hp), 4);
    }
    private void drawWheel(Graphics2D g, double cx, double cy, double len, double wid) {
        g.setColor(new Color(28, 26, 24));
        g.fill(new RoundRectangle2D.Double(cx - len / 2, cy - wid / 2, len, wid, 4, 4));
        g.setColor(new Color(80, 74, 66));
        double ph = (wheelSpin % 4 + 4) % 4;
        for (double k = -len / 2 + ph; k < len / 2; k += 4) g.draw(new Line2D.Double(cx + k, cy - wid / 2, cx + k, cy + wid / 2));
    }
}
class AIDriver {
    private final Buggy car;
    private final Track track;
    private double boostCooldown, stuckTime, reverseTime;
    AIDriver(Buggy car, Track track) { this.car = car; this.track = track; }
    InputState think(double dt, List<Rock> rocks) {
        InputState in = new InputState();
        int idx = track.nearestIndex(car.x, car.y);
        Point2D.Double target = track.centerline.get((idx + 16) % track.centerline.size());
        double desired = Math.atan2(target.y - car.y, target.x - car.x);
        double diff = Util.normalizeAngle(desired - car.angle);
        for (Rock r : rocks) {
            double dx = r.x - car.x, dy = r.y - car.y, d = Math.hypot(dx, dy);
            if (d < 80) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - car.angle);
                if (Math.abs(a) < 0.8) diff += a < 0 ? 0.5 : -0.5;
            }
        }
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        double bend = Math.abs(Util.normalizeAngle(track.tangentAngle(idx + 45) - track.tangentAngle(idx)));
        if (Math.abs(diff) > 1.4) in.throttle = 0.3;
        else if (bend > 0.35 && car.speed > 280) in.throttle = car.speed > 340 ? -0.6 : 0;
        else in.throttle = 1.0;
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.3 && bend < 0.3 && car.slopeAlong > 0.0005 && boostCooldown <= 0) boostCooldown = 1.2;
        in.boost = boostCooldown > 0.5;
        if (Math.abs(car.speed) < 15 && car.spinTimer <= 0 && car.alive) stuckTime += dt; else stuckTime = 0;
        if (stuckTime > 1.5) { reverseTime = 0.8; stuckTime = 0; }
        if (reverseTime > 0) {
            reverseTime -= dt;
            in.throttle = -1;
            in.steer = -in.steer;
            in.boost = false;
        }
        return in;
    }
}
class Rock {
    final double x, y, r;
    final boolean scrub;
    Rock(double x, double y, double r, boolean scrub) { this.x = x; this.y = y; this.r = r; this.scrub = scrub; }
}
class Camel {
    double x;
    final double y, scale, speed, phase;
    Camel(double x, double y, double scale, double speed, double phase) {
        this.x = x; this.y = y; this.scale = scale; this.speed = speed; this.phase = phase;
    }
}
class GamePanel extends JPanel implements Runnable, KeyListener {
    static final int W = 1280, H = 720, HORIZON = 104;
    static final int TOTAL_LAPS = 3;
    enum State { MENU, COUNTDOWN, RACING, FINISHED }
    private final Object lock = new Object();
    State state = State.MENU;
    private boolean vsAI = true;
    private volatile boolean running = true;
    private final Set<Integer> keys = ConcurrentHashMap.newKeySet();
    Track track;
    final DuneField dunes = new DuneField();
    final List<Buggy> buggies = new ArrayList<>();
    private final List<Rock> rocks = new ArrayList<>();
    private final List<Camel> camels = new ArrayList<>();
    private final List<double[]> palms = new ArrayList<>();
    private final double[][] ripples = new double[90][3];
    private final double[][] streamers = new double[140][3];
    private ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private BufferedImage terrain;
    private final BufferedImage frame = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private final int[] rowTmp = new int[W];
    private double countdown, raceTime, time, firstFinish = -1, windAngle = 0.4;
    private final Random rnd = new Random(14);
    private final List<double[]> slopeMarks = new ArrayList<>();
    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        buildWorld();
    }
    private void buildWorld() {
        track = new Track(640, 420, 515, 232, 3.2, 94, 720);
        int n = track.centerline.size();
        for (int i = 0; i < n; i += 12) {
            double[] gr = dunes.grad(track.centerline.get(i).x, track.centerline.get(i).y);
            double ta = track.tangentAngle(i);
            double along = -(gr[0] * Math.cos(ta) + gr[1] * Math.sin(ta));
            if (Math.abs(along) > 0.0012) slopeMarks.add(new double[]{track.centerline.get(i).x, track.centerline.get(i).y, ta, along});
        }
        for (int i = 0; i < n; i += 9) {
            if (rnd.nextDouble() < 0.45) {
                double side = rnd.nextBoolean() ? 1 : -1;
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 22 + rnd.nextDouble() * 50));
                if (p.y < HORIZON + 20 || p.y > H - 10 || p.x < 10 || p.x > W - 10) continue;
                if (track.distanceFromCenterline(p.x, p.y) < track.halfWidth + 14) continue;
                rocks.add(new Rock(p.x, p.y, 9 + rnd.nextDouble() * 9, rnd.nextDouble() < 0.4));
            }
        }
        double[][] palmSpots = {{600, 400}, {650, 372}, {700, 410}, {560, 430}, {735, 445}};
        for (double[] p : palmSpots) palms.add(new double[]{p[0], p[1], rnd.nextDouble() * 6, 0.8 + rnd.nextDouble() * 0.4});
        for (int i = 0; i < 6; i++) camels.add(new Camel(-40 - i * 46, 86, 0.8, 9, i * 0.9));
        for (int i = 0; i < 4; i++) camels.add(new Camel(700 - i * 30, 66, 0.45, 5, i * 1.3));
        for (double[] r : ripples) { r[0] = rnd.nextDouble() * W; r[1] = HORIZON + rnd.nextDouble() * (H - HORIZON); r[2] = 20 + rnd.nextDouble() * 40; }
        for (double[] s : streamers) { s[0] = rnd.nextDouble() * W; s[1] = HORIZON + rnd.nextDouble() * (H - HORIZON); s[2] = 0.5 + rnd.nextDouble(); }
        terrain = renderTerrain();
    }
    private BufferedImage renderTerrain() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Color low = new Color(196, 142, 78), high = new Color(246, 210, 140);
        Color shade = new Color(150, 96, 52), light = new Color(255, 236, 186);
        for (int y = 0; y < H; y += 2) {
            for (int x = 0; x < W; x += 2) {
                double h = dunes.h(x, y);
                double[] gr = dunes.grad(x, y);
                double lit = Util.clamp(0.5 + (-gr[0] * 0.8 - gr[1] * 0.6) * 90, 0, 1);
                Color base = Util.mix(low, high, Util.clamp(h / 1.3, 0, 1));
                Color c = lit < 0.5 ? Util.mix(shade, base, lit * 2) : Util.mix(base, light, (lit - 0.5) * 1.2);
                double band = h * 9;
                double frac = band - Math.floor(band);
                if (((int) Math.floor(band)) % 2 == 0) c = Util.mix(c, shade, 0.08);
                if (frac < 0.07) c = Util.mix(c, shade, 0.35);
                int rgb = c.getRGB();
                img.setRGB(x, y, rgb);
                if (x + 1 < W) img.setRGB(x + 1, y, rgb);
                if (y + 1 < H) { img.setRGB(x, y + 1, rgb); if (x + 1 < W) img.setRGB(x + 1, y + 1, rgb); }
            }
        }
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(650, 415), 70f, new float[]{0f, 0.7f, 1f},
                new Color[]{new Color(40, 140, 150), new Color(60, 170, 160), new Color(150, 170, 90, 0)}));
        g.fill(new Ellipse2D.Double(560, 370, 180, 92));
        g.setStroke(new BasicStroke((float) track.trackWidth + 10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(160, 104, 56, 90));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(214, 166, 104, 150));
        g.draw(track.offsetPath(0));
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(150, 100, 56, 80));
        for (double o : new double[]{-26, -12, 12, 26}) g.draw(track.offsetPath(o));
        int n = track.centerline.size();
        for (int i = 0; i < n; i += 20) {
            for (double side : new double[]{1, -1}) {
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 6));
                g.setColor(new Color(0, 0, 0, 60));
                g.fill(new Ellipse2D.Double(p.x - 1, p.y + 1, 7, 4));
                g.setColor((i / 20) % 2 == 0 ? new Color(220, 40, 30) : Color.WHITE);
                g.fill(new Ellipse2D.Double(p.x - 3, p.y - 3, 6, 6));
            }
        }
        Point2D.Double nr = track.normals.get(0);
        double tx = nr.y, ty = -nr.x;
        for (int i = 0; i < 10; i++) for (int row = 0; row < 2; row++) {
            Point2D.Double p = track.pointAtOffset(0, -track.halfWidth + (i + 0.5) * track.trackWidth / 10);
            g.setColor((i + row) % 2 == 0 ? Color.WHITE : new Color(30, 24, 20));
            g.fill(new Rectangle2D.Double(p.x + tx * row * 9 - 4.7, p.y + ty * row * 9 - 4.7, 9.4, 9.4));
        }
        g.dispose();
        return img;
    }
    private void setupRace() {
        buggies.clear();
        particles = new ParticleSystem();
        double ang = track.startAngle();
        Point2D.Double p1 = track.startPosition(-22), p2 = track.startPosition(22);
        Buggy b1 = new Buggy(p1.x, p1.y, ang, new Color(230, 80, 30), new Color(255, 240, 220), "1", particles);
        Buggy b2 = new Buggy(p2.x, p2.y, ang, new Color(30, 150, 170), new Color(250, 220, 60), vsAI ? "AI" : "2", particles);
        b1.lastArcLen = track.progress(b1.x, b1.y);
        b2.lastArcLen = track.progress(b2.x, b2.y);
        buggies.add(b1);
        buggies.add(b2);
        ai = vsAI ? new AIDriver(b2, track) : null;
        countdown = 3.999;
        raceTime = 0;
        firstFinish = -1;
        state = State.COUNTDOWN;
    }
    public void start() {
        Thread t = new Thread(this, "dune-loop");
        t.setDaemon(true);
        t.start();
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
        windAngle = 0.35 + 0.35 * Math.sin(time * 0.07);
        double wx = Math.cos(windAngle), wy = Math.sin(windAngle);
        for (double[] r : ripples) {
            r[0] += wx * 6 * dt; r[1] += wy * 6 * dt;
            if (r[0] > W + 40) r[0] = -40;
            if (r[1] > H + 10) r[1] = HORIZON;
        }
        for (double[] s : streamers) {
            s[0] += wx * 140 * s[2] * dt;
            s[1] += (wy * 140 * s[2] + Math.sin(time * 3 + s[0] * 0.02) * 20) * dt;
            if (s[0] > W + 20 || s[1] > H + 10) { s[0] = -20 - rnd.nextDouble() * 200; s[1] = HORIZON + rnd.nextDouble() * (H - HORIZON); }
        }
        for (Camel c : camels) {
            c.x += c.speed * dt;
            if (c.x > W + 60) c.x = -60;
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
        Buggy a = buggies.get(0), b = buggies.get(1);
        InputState i1 = new InputState();
        i1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        i1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        i1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState i2;
        if (vsAI) {
            i2 = ai.think(dt, rocks);
        } else {
            i2 = new InputState();
            i2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            i2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            i2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        if (!a.finished) a.update(dt, i1, track, dunes); else { a.speed *= 0.96; a.vx *= 0.96; a.vy *= 0.96; a.boosting = false; }
        if (!b.finished) b.update(dt, i2, track, dunes); else { b.speed *= 0.96; b.vx *= 0.96; b.vy *= 0.96; b.boosting = false; }
        collide(a, b);
        for (Buggy c : buggies) {
            for (Rock r : rocks) hitRock(c, r);
            if (c.justLapped) {
                Point2D.Double p = track.centerline.get(0);
                particles.burst(p.x, p.y, 40, 220, new Color(255, 220, 120), Particle.Kind.SPARK, 5);
            }
            if (!c.finished && c.lap >= TOTAL_LAPS) {
                c.finished = true;
                c.finishTime = raceTime;
                if (firstFinish < 0) firstFinish = raceTime;
            }
        }
        if ((a.finished && b.finished) || (firstFinish > 0 && raceTime - firstFinish > 10)) state = State.FINISHED;
    }
    private void collide(Buggy a, Buggy b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = Buggy.RADIUS * 2;
        if (d >= min || d < 1e-4) return;
        double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
        a.x -= nx * ov; a.y -= ny * ov;
        b.x += nx * ov; b.y += ny * ov;
        double vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
        if (vn >= 0) return;
        double j = -vn * 0.9 / 2;
        a.vx -= nx * j; a.vy -= ny * j;
        b.vx += nx * j; b.vy += ny * j;
        double rel = -vn;
        double dmg = Math.max(0, rel - 60) * 0.05;
        a.damage(dmg);
        b.damage(dmg);
        a.speed *= 0.93;
        b.speed *= 0.93;
        if (rel > 160) { a.spinOut(0.4); b.spinOut(0.4); }
        particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 10, 150, new Color(255, 210, 120), Particle.Kind.SPARK, 3);
    }
    private void hitRock(Buggy c, Rock r) {
        if (!c.alive) return;
        double dx = c.x - r.x, dy = c.y - r.y, d = Math.hypot(dx, dy), min = Buggy.RADIUS + r.r;
        if (d >= min || d < 1e-4) return;
        c.x += dx / d * (min - d + 0.5);
        c.y += dy / d * (min - d + 0.5);
        if (c.vx * dx + c.vy * dy > 0) return;
        if (r.scrub) {
            c.speed *= 0.85;
            particles.burst(r.x, r.y, 5, 80, new Color(120, 140, 60), Particle.Kind.SAND, 3);
        } else {
            c.damage(Math.abs(c.speed) * 0.06);
            c.speed *= -0.3;
            c.spinOut(0.4);
            particles.burst(r.x, r.y, 8, 120, new Color(140, 110, 80), Particle.Kind.SPARK, 3);
        }
    }
    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        synchronized (lock) {
            Graphics2D g = frame.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            renderScene(g);
            g.dispose();
            applyHeatShimmer();
            g = frame.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            renderOverlay(g);
            g.dispose();
        }
        g0.drawImage(frame, 0, 0, null);
    }
    private void renderScene(Graphics2D g) {
        g.drawImage(terrain, 0, 0, null);
        drawRipples(g);
        drawSlopeMarks(g);
        drawRocks(g);
        drawPalms(g);
        particles.draw(g);
        for (Buggy b : buggies) b.draw(g, time);
        drawStreamers(g);
        drawHorizon(g);
        g.setPaint(new GradientPaint(0, HORIZON, new Color(255, 170, 60, 30), 0, H, new Color(120, 40, 0, 50)));
        g.fillRect(0, HORIZON, W, H - HORIZON);
    }
    private void renderOverlay(Graphics2D g) {
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }
    private void applyHeatShimmer() {
        int[] px = ((DataBufferInt) frame.getRaster().getDataBuffer()).getData();
        for (int y = 30; y < H; y++) {
            double amp = y < HORIZON + 40 ? 2.6 : 0.9;
            int shift = (int) Math.round(Math.sin(y * 0.11 + time * 4.2) * Math.sin(y * 0.031 - time * 1.3) * amp);
            if (shift == 0) continue;
            int base = y * W;
            System.arraycopy(px, base, rowTmp, 0, W);
            for (int x = 0; x < W; x++) {
                int sx = Math.max(0, Math.min(W - 1, x - shift));
                px[base + x] = rowTmp[sx];
            }
        }
    }
    private void drawRipples(Graphics2D g) {
        g.setStroke(new BasicStroke(1.2f));
        double perp = windAngle + Math.PI / 2;
        double px = Math.cos(perp), py = Math.sin(perp), wx = Math.cos(windAngle), wy = Math.sin(windAngle);
        for (double[] r : ripples) {
            double len = r[2];
            for (int k = 0; k < 3; k++) {
                double ox = r[0] + wx * k * 7, oy = r[1] + wy * k * 7;
                Path2D.Double p = new Path2D.Double();
                for (int s = 0; s <= 8; s++) {
                    double t = (s / 8.0 - 0.5) * len;
                    double bend = Math.sin(s / 8.0 * Math.PI) * 4 + Math.sin(time * 0.8 + r[0] * 0.05) * 1.5;
                    double xx = ox + px * t + wx * bend, yy = oy + py * t + wy * bend;
                    if (s == 0) p.moveTo(xx, yy); else p.lineTo(xx, yy);
                }
                g.setColor(new Color(150, 96, 52, 70));
                g.draw(p);
                g.translate(-1, -1);
                g.setColor(new Color(255, 236, 190, 60));
                g.draw(p);
                g.translate(1, 1);
            }
        }
        g.setStroke(new BasicStroke(1f));
    }
    private void drawSlopeMarks(Graphics2D g) {
        double pulse = 0.6 + 0.4 * Math.sin(time * 4);
        for (double[] m : slopeMarks) {
            AffineTransform old = g.getTransform();
            g.translate(m[0], m[1]);
            boolean down = m[3] > 0;
            g.rotate(m[2] + (down ? 0 : Math.PI));
            int a = (int) Util.clamp(Math.abs(m[3]) * 60000 * (down ? pulse : 0.8), 40, 190);
            g.setColor(down ? new Color(255, 250, 220, a) : new Color(170, 60, 30, a));
            g.setStroke(new BasicStroke(3f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(-4, -8, 4, 0));
            g.draw(new Line2D.Double(4, 0, -4, 8));
            g.setTransform(old);
        }
        g.setStroke(new BasicStroke(1f));
    }
    private void drawRocks(Graphics2D g) {
        for (Rock r : rocks) {
            g.setColor(new Color(110, 60, 20, 70));
            g.fill(new Ellipse2D.Double(r.x - r.r + 5, r.y - r.r * 0.6 + 6, r.r * 2, r.r * 1.3));
            if (r.scrub) {
                for (int k = 0; k < 7; k++) {
                    double a = k * Math.PI * 2 / 7 + Math.sin(time * 2 + r.x) * 0.1;
                    g.setColor(new Color(100, 120, 50));
                    g.fill(new Ellipse2D.Double(r.x + Math.cos(a) * r.r * 0.5 - 4, r.y + Math.sin(a) * r.r * 0.5 - 4, 8, 8));
                }
                g.setColor(new Color(140, 150, 70));
                g.fill(new Ellipse2D.Double(r.x - 4, r.y - 4, 8, 8));
            } else {
                g.setColor(new Color(150, 100, 64));
                g.fill(new Ellipse2D.Double(r.x - r.r, r.y - r.r, r.r * 2, r.r * 1.7));
                g.setColor(new Color(196, 144, 96));
                g.fill(new Ellipse2D.Double(r.x - r.r * 0.6, r.y - r.r * 0.8, r.r, r.r * 0.8));
            }
        }
    }
    private void drawPalms(Graphics2D g) {
        for (double[] p : palms) {
            double sway = Math.sin(time * 1.4 + p[2]) * 0.12, s = p[3];
            g.setColor(new Color(90, 50, 10, 70));
            g.fill(new Ellipse2D.Double(p[0] + 6, p[1] + 8, 40 * s, 18 * s));
            g.setColor(new Color(110, 80, 50));
            g.fill(new Ellipse2D.Double(p[0] - 4, p[1] - 4, 8, 8));
            for (int k = 0; k < 7; k++) {
                double a = k * Math.PI * 2 / 7 + sway + p[2];
                AffineTransform old = g.getTransform();
                g.translate(p[0], p[1]);
                g.rotate(a);
                Path2D.Double leaf = new Path2D.Double();
                leaf.moveTo(0, 0);
                leaf.quadTo(14 * s, -7 * s, 30 * s, 2 * s);
                leaf.quadTo(14 * s, 5 * s, 0, 0);
                g.setColor(k % 2 == 0 ? new Color(60, 120, 50) : new Color(80, 150, 60));
                g.fill(leaf);
                g.setTransform(old);
            }
        }
    }
    private void drawStreamers(Graphics2D g) {
        double wx = Math.cos(windAngle), wy = Math.sin(windAngle);
        for (double[] s : streamers) {
            g.setColor(new Color(255, 230, 170, (int) (60 + 50 * s[2])));
            g.draw(new Line2D.Double(s[0], s[1], s[0] - wx * 14 * s[2], s[1] - wy * 14 * s[2]));
        }
    }
    private void drawHorizon(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(250, 170, 90), 0, HORIZON, new Color(255, 222, 160)));
        g.fillRect(0, 0, W, HORIZON);
        double pulse = 1 + 0.05 * Math.sin(time * 1.3);
        float r = (float) (70 * pulse);
        g.setPaint(new RadialGradientPaint(new Point2D.Double(1040, 52), r * 1.8f, new float[]{0f, 0.35f, 1f},
                new Color[]{new Color(255, 250, 220), new Color(255, 200, 110, 150), new Color(255, 180, 90, 0)}));
        g.fill(new Ellipse2D.Double(1040 - r * 1.8, 52 - r * 1.8, r * 3.6, r * 3.6));
        drawDuneLayer(g, 58, 18, 0.006, time * 3, new Color(232, 160, 96));
        drawCamels(g, 0.45);
        drawDuneLayer(g, 76, 16, 0.010, time * 7, new Color(214, 140, 78));
        drawCamels(g, 0.8);
        drawDuneLayer(g, 96, 12, 0.016, time * 13, new Color(190, 120, 64));
        g.setPaint(new GradientPaint(0, HORIZON - 8, new Color(190, 120, 64, 0), 0, HORIZON + 10, new Color(120, 70, 30, 120)));
        g.fillRect(0, HORIZON - 8, W, 18);
    }
    private void drawDuneLayer(Graphics2D g, double base, double amp, double freq, double scroll, Color c) {
        Path2D.Double p = new Path2D.Double();
        p.moveTo(0, HORIZON);
        for (int x = 0; x <= W; x += 8) {
            double xx = x + scroll;
            double y = base - Math.abs(Math.sin(xx * freq)) * amp - Math.sin(xx * freq * 2.7) * amp * 0.3;
            p.lineTo(x, y);
        }
        p.lineTo(W, HORIZON);
        p.closePath();
        g.setColor(c);
        g.fill(p);
    }
    private void drawCamels(Graphics2D g, double scaleSel) {
        for (Camel c : camels) {
            if (c.scale != scaleSel) continue;
            AffineTransform old = g.getTransform();
            g.translate(c.x, c.y);
            g.scale(c.scale, c.scale);
            Color sil = c.scale > 0.6 ? new Color(90, 50, 30) : new Color(150, 90, 50);
            g.setColor(sil);
            double step = time * 4 + c.phase;
            g.setStroke(new BasicStroke(2.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double[] legX = {-9, -5, 7, 11};
            for (int k = 0; k < 4; k++) {
                double sw = Math.sin(step + (k % 2) * Math.PI) * 4;
                g.draw(new Line2D.Double(legX[k], -4, legX[k] + sw, 10));
            }
            g.setStroke(new BasicStroke(1f));
            g.fill(new Ellipse2D.Double(-14, -14, 30, 13));
            g.fill(new Ellipse2D.Double(-6, -22, 12, 12));
            Path2D.Double neck = new Path2D.Double();
            neck.moveTo(13, -10);
            neck.quadTo(22, -14, 20, -24);
            neck.lineTo(27, -24);
            neck.lineTo(27, -20);
            neck.lineTo(23, -20);
            neck.quadTo(24, -9, 15, -5);
            neck.closePath();
            g.fill(neck);
            g.draw(new Line2D.Double(-14, -9, -18, -2));
            g.setTransform(old);
        }
    }
    private void centerText(Graphics2D g, String s, int y, Color c) {
        FontMetrics fm = g.getFontMetrics();
        int x = (W - fm.stringWidth(s)) / 2;
        g.setColor(new Color(60, 20, 0, 160));
        g.drawString(s, x + 3, y + 3);
        g.setColor(c);
        g.drawString(s, x, y);
    }
    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(60, 25, 0, 140));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("Serif", Font.BOLD, 70));
        centerText(g, "SAHARA DUNE BUGGY", 210, Util.mix(new Color(255, 200, 90), new Color(255, 245, 210), 0.5 + 0.5 * Math.sin(time * 2)));
        g.setFont(new Font("SansSerif", Font.PLAIN, 20));
        centerText(g, "Extreme Sports Racing #14  ·  Golden Hour Sahara Edition", 254, new Color(255, 230, 180));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        centerText(g, "[1] Two Players        [2] vs Computer", 345, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        centerText(g, "P1: W A S D + SPACE nitro     P2: Arrows + ENTER nitro", 400, new Color(255, 236, 200));
        centerText(g, "Dune slopes matter: downhill (bright chevrons) is fast, uphill drags.", 446, new Color(255, 236, 200));
        centerText(g, "Soft sand off the track slows you. Rocks hurt, scrub just slows. 3 laps.", 474, new Color(255, 236, 200));
    }
    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("Serif", Font.BOLD, 120));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        centerText(g, txt, H / 2 + 40, new Color(255, 230, 150));
    }
    private void drawHud(Graphics2D g) {
        if (buggies.size() < 2) return;
        Buggy a = buggies.get(0), b = buggies.get(1);
        drawPanel(g, a, 14, "P1");
        drawPanel(g, b, W - 254, vsAI ? "CPU" : "P2");
        g.setColor(new Color(70, 30, 0, 170));
        g.fillRoundRect(W / 2 - 140, 8, 280, 50, 18, 18);
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        centerText(g, String.format("%02d:%05.2f", (int) (raceTime / 60), raceTime % 60), 34, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 13));
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? "P1" : (vsAI ? "CPU" : "P2");
        centerText(g, "LEADER " + lead + "   WIND " + (int) Math.toDegrees(windAngle) + "°", 51, new Color(255, 210, 140));
    }
    private void drawPanel(Graphics2D g, Buggy c, int x, String tag) {
        g.setColor(new Color(70, 30, 0, 170));
        g.fillRoundRect(x, 8, 240, 78, 16, 16);
        g.setColor(c.body);
        g.fillRoundRect(x, 8, 9, 78, 8, 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        String lapTxt = c.finished ? String.format("DONE %.2fs", c.finishTime) : "LAP " + Math.min(c.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(tag + "  " + lapTxt, x + 18, 28);
        g.setFont(new Font("Monospaced", Font.PLAIN, 12));
        g.drawString(String.format("%3d km/h", (int) (Math.hypot(c.vx, c.vy) * 0.35)), x + 168, 28);
        g.setColor(new Color(40, 20, 10));
        g.fillRect(x + 18, 38, 210, 8);
        g.fillRect(x + 18, 52, 210, 8);
        double hp = Util.clamp(c.health / 100, 0, 1);
        g.setColor(Util.mix(new Color(220, 50, 40), new Color(120, 210, 80), hp));
        g.fillRect(x + 18, 38, (int) (210 * hp), 8);
        g.setColor(new Color(255, 150, 40));
        g.fillRect(x + 18, 52, (int) (210 * Util.clamp(c.boostFuel / 100, 0, 1)), 8);
        double sl = Util.clamp(c.slopeAlong * 400, -1, 1);
        g.setColor(new Color(40, 20, 10));
        g.fillRect(x + 18, 68, 210, 8);
        g.setColor(sl >= 0 ? new Color(255, 240, 200) : new Color(200, 70, 40));
        int mid = x + 18 + 105;
        if (sl >= 0) g.fillRect(mid, 68, (int) (105 * sl), 8); else g.fillRect(mid + (int) (105 * sl), 68, (int) (-105 * sl), 8);
        g.setColor(Color.WHITE);
        g.drawLine(mid, 66, mid, 78);
        g.setFont(new Font("Monospaced", Font.PLAIN, 9));
        g.drawString(sl > 0.15 ? "DOWNHILL" : sl < -0.15 ? "UPHILL" : "FLAT", x + 20, 84);
    }
    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(60, 25, 0, 170));
        g.fillRect(0, 0, W, H);
        Buggy a = buggies.get(0), b = buggies.get(1);
        String winner;
        if (a.finished && (!b.finished || a.finishTime <= b.finishTime)) winner = "PLAYER 1";
        else if (b.finished) winner = vsAI ? "COMPUTER" : "PLAYER 2";
        else winner = "NOBODY";
        g.setFont(new Font("Serif", Font.BOLD, 64));
        centerText(g, "CHECKERED FLAG", H / 2 - 80, new Color(255, 210, 110));
        g.setFont(new Font("SansSerif", Font.BOLD, 32));
        centerText(g, "WINNER: " + winner, H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        centerText(g, String.format("P1 %s   |   %s %s", a.finished ? String.format("%.2fs", a.finishTime) : "DNF",
                vsAI ? "CPU" : "P2", b.finished ? String.format("%.2fs", b.finishTime) : "DNF"), H / 2 + 25, new Color(255, 230, 190));
        centerText(g, "R = rematch    M = menu    ESC = quit", H / 2 + 70, new Color(255, 210, 140));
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
                else if (code == KeyEvent.VK_M) { state = State.MENU; buggies.clear(); }
            }
        }
        if (code == KeyEvent.VK_ESCAPE) System.exit(0);
    }
    @Override
    public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }

    @Override
    public void keyTyped(KeyEvent e) {}
}
