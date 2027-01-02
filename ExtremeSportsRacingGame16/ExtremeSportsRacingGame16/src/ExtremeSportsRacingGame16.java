import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame16 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Boardwalk Inline Rush — Extreme Sports Racing #16");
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
    enum Kind { SPARK, DUST, STAR, POP }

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
        vx *= 0.95;
        vy *= 0.95;
        if (kind == Kind.POP) vy += 50 * dt;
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
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.4 + rnd.nextDouble() * 0.6,
                    size * (0.6 + rnd.nextDouble() * 0.8), -size * 0.5, c, kind));
        }
    }

    synchronized void draw(Graphics2D g) {
        Composite old = g.getComposite();
        for (Particle p : particles) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, p.alpha()));
            g.setColor(p.color);
            double s = Math.max(0.5, p.size);
            if (p.kind == Particle.Kind.STAR) {
                g.draw(new Line2D.Double(p.x - s, p.y, p.x + s, p.y));
                g.draw(new Line2D.Double(p.x, p.y - s, p.x, p.y + s));
            } else if (p.kind == Particle.Kind.SPARK) {
                g.draw(new Line2D.Double(p.x, p.y, p.x - p.vx * 0.03, p.y - p.vy * 0.03));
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
    final double trackWidth, halfWidth, cx, cy;

    Track(double cx, double cy, double ax, double by, double pinch, double trackWidth, int samples) {
        this.cx = cx; this.cy = cy;
        this.trackWidth = trackWidth;
        this.halfWidth = trackWidth / 2;
        List<Point2D.Double> raw = new ArrayList<>();
        int dense = 3000;
        for (int i = 0; i < dense; i++) {
            double t = Math.PI / 2 - 2 * Math.PI * i / dense;
            double r = 1 + pinch * Math.cos(2 * t);
            raw.add(new Point2D.Double(cx + ax * r * Math.cos(t), cy + by * r * Math.sin(t)));
        }
        centerline.addAll(resample(raw, samples));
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
        int s = 0;
        for (int k = 0; k < count; k++) {
            double target = total * k / count;
            while (s < m - 1 && cum[s + 1] < target) s++;
            Point2D.Double a = pts.get(s), b = pts.get((s + 1) % m);
            double t = (target - cum[s]) / Math.max(1e-9, cum[s + 1] - cum[s]);
            out.add(new Point2D.Double(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t));
        }
        return out;
    }

    int wrap(int i) {
        int n = centerline.size();
        return ((i % n) + n) % n;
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
        index = wrap(index);
        Point2D.Double p = centerline.get(index), nr = normals.get(index);
        return new Point2D.Double(p.x + nr.x * offset, p.y + nr.y * offset);
    }

    double tangentAngle(int idx) {
        Point2D.Double nr = normals.get(wrap(idx));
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

class Rail {
    final int from, to;
    final double offset;
    Rail(int from, int to, double offset) { this.from = from; this.to = to; this.offset = offset; }

    boolean covers(Track t, int idx) {
        int n = t.centerline.size();
        int d = ((idx - from) % n + n) % n;
        return d <= ((to - from) % n + n) % n;
    }
}

class Walker {
    final Point2D.Double a, b;
    final double speed;
    final boolean hasDog;
    final Color shirt;
    double t, dir = 1, pause, startled, cooldown, stepPhase;
    double x, y, dogX, dogY;

    Walker(Point2D.Double a, Point2D.Double b, double speed, boolean hasDog, Color shirt, double t0) {
        this.a = a; this.b = b; this.speed = speed; this.hasDog = hasDog; this.shirt = shirt; this.t = t0;
        x = a.x + (b.x - a.x) * t; y = a.y + (b.y - a.y) * t;
        dogX = x; dogY = y;
    }

    void update(double dt, double time) {
        cooldown = Math.max(0, cooldown - dt);
        if (startled > 0) { startled -= dt; return; }
        if (pause > 0) { pause -= dt; return; }
        double len = Math.max(1, a.distance(b));
        t += dir * speed * dt / len;
        stepPhase += dt * speed * 0.25;
        if (t >= 1) { t = 1; dir = -1; pause = 1 + Math.random() * 2.5; }
        if (t <= 0) { t = 0; dir = 1; pause = 1 + Math.random() * 2.5; }
        x = a.x + (b.x - a.x) * t;
        y = a.y + (b.y - a.y) * t;
        if (hasDog) {
            double ang = heading() + Math.sin(time * 3 + a.x) * 0.9;
            double tx = x + Math.cos(ang) * 20, ty = y + Math.sin(ang) * 20;
            dogX += (tx - dogX) * Math.min(1, dt * 4);
            dogY += (ty - dogY) * Math.min(1, dt * 4);
        }
    }

    double heading() { return Math.atan2((b.y - a.y) * dir, (b.x - a.x) * dir); }

    void draw(Graphics2D g, double time) {
        if (hasDog) {
            g.setColor(new Color(60, 40, 30, 180));
            g.draw(new Line2D.Double(x, y, dogX, dogY));
            AffineTransform old = g.getTransform();
            g.translate(dogX, dogY);
            g.rotate(Math.atan2(dogY - y, dogX - x));
            g.setColor(new Color(0, 0, 0, 60));
            g.fill(new Ellipse2D.Double(-6, -2, 14, 7));
            g.setColor(new Color(170, 110, 60));
            g.fill(new Ellipse2D.Double(-7, -3.5, 13, 7));
            g.fill(new Ellipse2D.Double(4, -3, 6, 6));
            double wag = Math.sin(time * 18) * 3;
            g.setStroke(new BasicStroke(2f));
            g.draw(new Line2D.Double(-7, 0, -11, wag));
            g.setStroke(new BasicStroke(1f));
            g.setColor(new Color(90, 50, 30));
            g.fill(new Ellipse2D.Double(5, -4, 3, 3));
            g.fill(new Ellipse2D.Double(5, 1, 3, 3));
            g.setTransform(old);
        }
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(heading());
        g.setColor(new Color(0, 0, 0, 60));
        g.fill(new Ellipse2D.Double(-5, -6, 14, 14));
        double step = (pause > 0 || startled > 0) ? 0 : Math.sin(stepPhase) * 4;
        g.setColor(new Color(50, 50, 70));
        g.fill(new Ellipse2D.Double(-2 + step, -5, 5, 3.5));
        g.fill(new Ellipse2D.Double(-2 - step, 1.5, 5, 3.5));
        g.setColor(shirt);
        g.fill(new RoundRectangle2D.Double(-4, -7, 8, 14, 5, 5));
        g.setColor(new Color(225, 180, 140));
        g.fill(new Ellipse2D.Double(-3.5, -3.5, 7, 7));
        g.setColor(new Color(70, 40, 20));
        g.fill(new Arc2D.Double(-3.5, -3.5, 7, 7, 90, 180, Arc2D.PIE));
        g.setTransform(old);
        if (startled > 0) {
            g.setColor(Color.WHITE);
            g.fill(new RoundRectangle2D.Double(x - 6, y - 26, 12, 14, 6, 6));
            g.setColor(new Color(220, 40, 40));
            g.setFont(new Font("SansSerif", Font.BOLD, 12));
            g.drawString("!", (int) x - 2, (int) y - 14);
        }
    }
}

class Skater {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, grinding, alive = true, finished, justLapped;
    double respawnTimer, stumble, finishTime = -1, stride, grindTime;
    int lap, stumbles;
    double lastArcLen, unwrappedDistance;
    final Color shirt, helmet;
    final String label;
    final ParticleSystem particles;

    static final double MAX_SPEED = 330, MAX_REVERSE = -60, ACCEL = 230, BRAKE = 420;
    static final double FRICTION = 70, TURN_RATE = 3.4, GRIP = 7, BOOST_MULT = 1.3, GRIND_MULT = 1.5, RADIUS = 11;

    Skater(double x, double y, double angle, Color shirt, Color helmet, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.shirt = shirt; this.helmet = helmet; this.label = label; this.particles = ps;
    }

    void update(double dt, InputState in, Track track, List<Rail> rails) {
        justLapped = false;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        int idx = track.nearestIndex(x, y);
        double off = track.lateralOffset(idx, x, y);
        boolean onTrack = Math.abs(off) < track.halfWidth;
        Rail rail = null;
        for (Rail r : rails) if (r.covers(track, idx) && Math.abs(off - r.offset) < 9) rail = r;
        boolean wantGrind = rail != null && in.boost && speed > 110 && stumble <= 0
                && Math.cos(angle - track.tangentAngle(idx)) > 0.8;
        grinding = wantGrind;
        if (grinding) {
            double pull = (rail.offset - off) * Math.min(1, dt * 10);
            Point2D.Double nr = track.normals.get(idx);
            x += nr.x * pull;
            y += nr.y * pull;
            angle += Util.normalizeAngle(track.tangentAngle(idx) - angle) * Math.min(1, dt * 6);
            grindTime += dt;
        } else {
            grindTime = 0;
        }

        if (stumble > 0) {
            stumble -= dt;
            speed = Math.max(0, speed - 260 * dt);
            angle += Math.sin(stumble * 30) * dt * 2;
            boosting = false;
        } else {
            applyControls(dt, in, onTrack);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double blend = Util.clamp((grinding ? 14 : GRIP) * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x += vx * dt;
        y += vy * dt;
        x = Util.clamp(x, 10, GamePanel.W - 10);
        y = Util.clamp(y, 10, GamePanel.H - 10);
        stride += Math.abs(speed) * dt * (grinding ? 0 : 0.045);

        double s = track.progress(x, y);
        double delta = s - lastArcLen;
        if (delta < -track.totalLength / 2) delta += track.totalLength;
        else if (delta > track.totalLength / 2) delta -= track.totalLength;
        unwrappedDistance += delta;
        lastArcLen = s;
        int newLap = Math.max(0, (int) Math.floor(unwrappedDistance / track.totalLength));
        if (newLap > lap) justLapped = true;
        lap = newLap;

        if (grinding) boostFuel = Math.min(100, boostFuel + 10 * dt);
        else if (boosting) boostFuel = Math.max(0, boostFuel - 38 * dt);
        else boostFuel = Math.min(100, boostFuel + 12 * dt);
        emit(onTrack);
    }

    private void applyControls(double dt, InputState in, boolean onTrack) {
        boosting = !grinding && in.boost && boostFuel > 5 && in.throttle > 0;
        double mult = grinding ? GRIND_MULT : boosting ? BOOST_MULT : 1;
        double top = MAX_SPEED * mult * (onTrack ? 1 : 0.4);
        if (grinding) speed += ACCEL * 1.4 * dt;
        else if (in.throttle > 0.05) speed += ACCEL * mult * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.4) * dt;
        else speed = speed > 0 ? Math.max(0, speed - FRICTION * dt) : Math.min(0, speed + FRICTION * dt);
        if (speed > top) speed = Math.max(top, speed - (onTrack ? 200 : 500) * dt);
        speed = Math.max(MAX_REVERSE, speed);
        if (!grinding) {
            double sf = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.45, 1);
            angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
        }
    }

    private void emit(boolean onTrack) {
        if (grinding) {
            for (int k = 0; k < 3; k++) {
                particles.add(new Particle(x, y, -vx * 0.3 + (Math.random() - 0.5) * 160, -vy * 0.3 + (Math.random() - 0.5) * 160,
                        0.25 + Math.random() * 0.2, 2, 0, Math.random() < 0.5 ? new Color(255, 230, 120) : new Color(255, 160, 60), Particle.Kind.SPARK));
            }
        } else if (!onTrack && Math.abs(speed) > 40 && Math.random() < 0.5) {
            particles.add(new Particle(x, y, -vx * 0.2, -vy * 0.2, 0.5, 4, 8, new Color(240, 210, 160), Particle.Kind.DUST));
        }
        if (boosting && Math.random() < 0.5) {
            particles.add(new Particle(x - Math.cos(angle) * 12, y - Math.sin(angle) * 12, (Math.random() - 0.5) * 40, (Math.random() - 0.5) * 40,
                    0.4, 3, -3, new Color(120, 240, 255), Particle.Kind.STAR));
        }
    }

    void stumbleInto(double sx, double sy) {
        if (stumble > 0 || !alive) return;
        stumble = 0.9;
        stumbles++;
        speed *= 0.35;
        health -= 6;
        if (health <= 0) wipeout();
        particles.burst(x, y, 8, 120, new Color(255, 255, 255), Particle.Kind.STAR, 4);
    }

    void damage(double amt) {
        if (!alive) return;
        health -= amt;
        if (health <= 0) wipeout();
    }

    private void wipeout() {
        health = 0;
        alive = false;
        respawnTimer = 2.0;
        particles.burst(x, y, 20, 160, new Color(255, 240, 120), Particle.Kind.STAR, 6);
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = vx = vy = 0;
        stumble = 0;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.tangentAngle(idx);
    }

    void draw(Graphics2D g, double time) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(angle + (stumble > 0 ? Math.sin(time * 30) * 0.4 : 0));
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new Ellipse2D.Double(-9, -9, 22, 22));
        if (boosting) {
            g.setColor(new Color(120, 240, 255, 90));
            g.fill(new Ellipse2D.Double(-24, -8, 20, 16));
        }
        double st = grinding ? 0 : Math.sin(stride);
        double legSpread = grinding ? 0 : 0.35;
        drawSkate(g, -3 + st * 7, -5 - Math.abs(st) * 2, -legSpread * Math.max(0, st));
        drawSkate(g, -3 - st * 7, 5 + Math.abs(st) * 2, legSpread * Math.max(0, -st));
        if (grinding) g.rotate(Math.PI / 2 * 0.8);
        double arm = grinding ? 0 : Math.sin(stride) * 5;
        double flail = stumble > 0 ? Math.sin(time * 25) * 8 : 0;
        g.setColor(new Color(225, 180, 140));
        g.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(0, -7, -arm + flail, grinding ? -15 : -11));
        g.draw(new Line2D.Double(0, 7, arm - flail, grinding ? 15 : 11));
        g.setStroke(new BasicStroke(1f));
        g.setColor(shirt);
        g.fill(new RoundRectangle2D.Double(-5, -8, 10, 16, 6, 6));
        g.setColor(shirt.darker());
        g.fill(new Rectangle2D.Double(-5, -1, 10, 2));
        g.setColor(helmet);
        g.fill(new Ellipse2D.Double(-4.5, -4.5, 9, 9));
        g.setColor(new Color(255, 255, 255, 170));
        g.fill(new Ellipse2D.Double(0, -2.5, 3, 2));
        g.setTransform(old);
        g.setColor(Color.WHITE);
        g.setFont(new Font("SansSerif", Font.BOLD, 9));
        g.drawString(label, (int) x - 3, (int) y + 22);
        double hp = Util.clamp(health / 100, 0, 1);
        g.setColor(new Color(0, 0, 0, 120));
        g.fillRect((int) x - 14, (int) y - 22, 28, 4);
        g.setColor(Util.mix(new Color(230, 50, 80), new Color(80, 220, 160), hp));
        g.fillRect((int) x - 14, (int) y - 22, (int) (28 * hp), 4);
    }

    private void drawSkate(Graphics2D g, double ox, double oy, double rot) {
        AffineTransform old = g.getTransform();
        g.translate(ox, oy);
        g.rotate(rot);
        g.setColor(new Color(30, 30, 40));
        g.fill(new RoundRectangle2D.Double(-7, -2, 15, 4, 3, 3));
        g.setColor(new Color(250, 220, 60));
        for (int k = 0; k < 4; k++) g.fill(new Ellipse2D.Double(-6 + k * 3.6, -1.2, 2.4, 2.4));
        g.setTransform(old);
    }
}

class AIDriver {
    private final Skater sk;
    private final Track track;
    private double stuckTime, reverseTime;

    AIDriver(Skater sk, Track track) { this.sk = sk; this.track = track; }

    InputState think(double dt, List<Walker> walkers, List<Rail> rails) {
        InputState in = new InputState();
        int idx = track.nearestIndex(sk.x, sk.y);
        double laneOffset = 0;
        boolean railAhead = false;
        for (Rail r : rails) {
            if (r.covers(track, idx + 14) && r.covers(track, idx + 2)) { laneOffset = r.offset; railAhead = true; }
            else if (r.covers(track, idx + 30)) { laneOffset = r.offset; railAhead = true; }
        }
        Point2D.Double target = track.pointAtOffset(idx + 14, laneOffset);
        double desired = Math.atan2(target.y - sk.y, target.x - sk.x);
        double diff = Util.normalizeAngle(desired - sk.angle);
        for (Walker w : walkers) {
            for (int k = 0; k < (w.hasDog ? 2 : 1); k++) {
                double wx = k == 0 ? w.x : w.dogX, wy = k == 0 ? w.y : w.dogY;
                double dx = wx - sk.x, dy = wy - sk.y, d = Math.hypot(dx, dy);
                if (d < 70 && !sk.grinding) {
                    double a = Util.normalizeAngle(Math.atan2(dy, dx) - sk.angle);
                    if (Math.abs(a) < 0.7) diff += a < 0 ? 0.7 : -0.7;
                }
            }
        }
        in.steer = Util.clamp(diff * 2, -1, 1);
        double bend = Math.abs(Util.normalizeAngle(track.tangentAngle(idx + 40) - track.tangentAngle(idx)));
        in.throttle = Math.abs(diff) > 1.5 ? 0.3 : (bend > 0.7 && sk.speed > 280 ? 0 : 1);
        double off = track.lateralOffset(idx, sk.x, sk.y);
        in.boost = railAhead && Math.abs(off - laneOffset) < 12 && sk.boostFuel > 0;
        if (!railAhead && sk.boostFuel > 70 && bend < 0.25) in.boost = true;
        if (Math.abs(sk.speed) < 15 && sk.stumble <= 0) stuckTime += dt; else stuckTime = 0;
        if (stuckTime > 1.5) { reverseTime = 0.7; stuckTime = 0; }
        if (reverseTime > 0) {
            reverseTime -= dt;
            in.throttle = -1;
            in.steer = -in.steer;
            in.boost = false;
        }
        return in;
    }
}

class GamePanel extends JPanel implements Runnable, KeyListener {
    static final int W = 1280, H = 720;
    static final int TOTAL_LAPS = 3;

    enum State { MENU, COUNTDOWN, RACING, FINISHED }

    private final Object lock = new Object();
    State state = State.MENU;
    private boolean vsAI = true;
    private volatile boolean running = true;
    private final Set<Integer> keys = ConcurrentHashMap.newKeySet();

    Track track;
    final List<Skater> skaters = new ArrayList<>();
    private final List<Walker> walkers = new ArrayList<>();
    private final List<Rail> rails = new ArrayList<>();
    private final List<double[]> palms = new ArrayList<>();
    private final List<double[]> gulls = new ArrayList<>();
    private ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private BufferedImage staticLayer;
    private final BufferedImage frame = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private double countdown, raceTime, time, firstFinish = -1;
    private final Random rnd = new Random(16);
    private static final int SHORE = 120;
    private static final double WHEEL_X = 640, WHEEL_Y = 410, WHEEL_R = 100;

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        buildWorld();
    }

    private void buildWorld() {
        track = new Track(640, 418, 345, 322, 0.45, 82, 720);
        int n = track.centerline.size();
        int[][] railDefs = {{40, 95, 1}, {200, 250, -1}, {400, 455, 1}, {560, 610, -1}};
        for (int[] r : railDefs) rails.add(new Rail(r[0], r[1], r[2] * track.halfWidth * 0.55));
        int[] crossIdx = {130, 300, 345, 500, 650, 690};
        Color[] shirts = {new Color(240, 90, 120), new Color(80, 170, 220), new Color(250, 210, 80), new Color(120, 200, 120),
                new Color(240, 240, 240), new Color(180, 110, 220)};
        for (int k = 0; k < crossIdx.length; k++) {
            int i = crossIdx[k];
            Point2D.Double a = track.pointAtOffset(i - 6, -track.halfWidth - 22);
            Point2D.Double b = track.pointAtOffset(i + 6, track.halfWidth + 22);
            if (k % 2 == 1) { Point2D.Double t = a; a = b; b = t; }
            walkers.add(new Walker(a, b, 26 + rnd.nextDouble() * 20, k % 2 == 0, shirts[k % shirts.length], rnd.nextDouble()));
        }
        int[] strollIdx = {60, 260, 470};
        for (int k = 0; k < strollIdx.length; k++) {
            int i = strollIdx[k];
            double off = (k % 2 == 0 ? -1 : 1) * track.halfWidth * 0.2;
            walkers.add(new Walker(track.pointAtOffset(i, off), track.pointAtOffset(i + 30, off), 22, k == 1, shirts[(k + 3) % shirts.length], rnd.nextDouble()));
        }
        for (int i = 0; i < n; i += 30) {
            double side = (i / 30) % 2 == 0 ? 1 : -1;
            Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 34));
            if (track.distanceFromCenterline(p.x, p.y) < track.halfWidth + 24 || p.y < SHORE + 20) continue;
            if (Math.hypot(p.x - WHEEL_X, p.y - WHEEL_Y) < WHEEL_R + 30) continue;
            palms.add(new double[]{p.x, p.y, rnd.nextDouble() * 6, 0.8 + rnd.nextDouble() * 0.4});
        }
        for (int i = 0; i < 5; i++) gulls.add(new double[]{rnd.nextDouble() * W, 20 + rnd.nextDouble() * 80, 30 + rnd.nextDouble() * 30, rnd.nextDouble() * 6});
        staticLayer = renderStatic();
    }

    private BufferedImage renderStatic() {
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, SHORE, new Color(238, 196, 150), 0, H, new Color(214, 160, 120)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(9);
        for (int i = 0; i < 1500; i++) {
            g.setColor(new Color(180 + r.nextInt(60), 130 + r.nextInt(50), 100 + r.nextInt(40), 90));
            g.fill(new Ellipse2D.Double(r.nextDouble() * W, SHORE + r.nextDouble() * (H - SHORE), 2, 2));
        }
        Area plaza = new Area(track.offsetPath(0));
        g.setColor(new Color(150, 120, 140));
        g.fill(plaza);
        g.setColor(new Color(170, 140, 158));
        for (int y = 0; y < H; y += 24) for (int x = (y / 24) % 2 * 12; x < W; x += 24) {
            if (plaza.contains(x, y)) g.fill(new Rectangle2D.Double(x, y, 12, 12));
        }
        g.setColor(new Color(150, 90, 50, 120));
        g.setStroke(new BasicStroke((float) track.trackWidth + 14, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(track.offsetPath(0));
        g.setColor(new Color(176, 120, 72));
        g.setStroke(new BasicStroke((float) track.trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(track.offsetPath(0));
        int n = track.centerline.size();
        g.setStroke(new BasicStroke(1f));
        for (int i = 0; i < n; i++) {
            Point2D.Double a = track.pointAtOffset(i, track.halfWidth), b = track.pointAtOffset(i, -track.halfWidth);
            g.setColor(i % 2 == 0 ? new Color(120, 76, 42, 120) : new Color(200, 150, 100, 70));
            g.draw(new Line2D.Double(a, b));
        }
        g.setStroke(new BasicStroke(2.5f));
        g.setColor(new Color(240, 240, 235));
        g.draw(track.offsetPath(track.halfWidth + 4));
        g.draw(track.offsetPath(-track.halfWidth - 4));
        g.setStroke(new BasicStroke(1f));
        for (Rail rl : rails) {
            Path2D.Double p = new Path2D.Double();
            int len = ((rl.to - rl.from) % n + n) % n;
            for (int k = 0; k <= len; k++) {
                Point2D.Double q = track.pointAtOffset(rl.from + k, rl.offset);
                if (k == 0) p.moveTo(q.x, q.y); else p.lineTo(q.x, q.y);
                if (k % 8 == 0) {
                    g.setColor(new Color(60, 60, 70));
                    g.fill(new Ellipse2D.Double(q.x - 3, q.y - 3, 6, 6));
                }
            }
            g.setColor(new Color(0, 0, 0, 70));
            g.setStroke(new BasicStroke(6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.translate(3, 3);
            g.draw(p);
            g.translate(-3, -3);
            g.setColor(new Color(150, 160, 175));
            g.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(p);
            g.setColor(new Color(235, 240, 250));
            g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(p);
            g.setStroke(new BasicStroke(1f));
        }
        Point2D.Double nr = track.normals.get(0);
        double tx = nr.y, ty = -nr.x;
        for (int i = 0; i < 10; i++) for (int row = 0; row < 2; row++) {
            Point2D.Double p = track.pointAtOffset(0, -track.halfWidth + (i + 0.5) * track.trackWidth / 10);
            g.setColor((i + row) % 2 == 0 ? Color.WHITE : new Color(40, 30, 40));
            g.fill(new Rectangle2D.Double(p.x + tx * row * 8.2 - 4.1, p.y + ty * row * 8.2 - 4.1, 8.2, 8.2));
        }
        g.dispose();
        return img;
    }

    private void setupRace() {
        skaters.clear();
        particles = new ParticleSystem();
        double ang = track.startAngle();
        Point2D.Double p1 = track.startPosition(-18), p2 = track.startPosition(18);
        Skater s1 = new Skater(p1.x, p1.y, ang, new Color(250, 80, 130), new Color(255, 220, 60), "1", particles);
        Skater s2 = new Skater(p2.x, p2.y, ang, new Color(40, 190, 200), new Color(250, 250, 250), vsAI ? "AI" : "2", particles);
        s1.lastArcLen = track.progress(s1.x, s1.y);
        s2.lastArcLen = track.progress(s2.x, s2.y);
        skaters.add(s1);
        skaters.add(s2);
        ai = vsAI ? new AIDriver(s2, track) : null;
        countdown = 3.999;
        raceTime = 0;
        firstFinish = -1;
        state = State.COUNTDOWN;
    }

    public void start() {
        Thread t = new Thread(this, "boardwalk-loop");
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
        for (Walker w : walkers) w.update(dt, time);
        for (double[] gl : gulls) {
            gl[0] += gl[2] * dt;
            if (gl[0] > W + 30) { gl[0] = -30; gl[1] = 20 + rnd.nextDouble() * 80; }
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
        Skater a = skaters.get(0), b = skaters.get(1);
        InputState i1 = new InputState();
        i1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        i1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        i1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState i2;
        if (vsAI) {
            i2 = ai.think(dt, walkers, rails);
        } else {
            i2 = new InputState();
            i2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            i2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            i2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        if (!a.finished) a.update(dt, i1, track, rails); else coast(a);
        if (!b.finished) b.update(dt, i2, track, rails); else coast(b);
        collide(a, b);
        for (Skater s : skaters) {
            for (Walker w : walkers) pedestrian(s, w);
            if (s.justLapped) {
                Point2D.Double p = track.centerline.get(0);
                Color[] c = {new Color(255, 120, 160), new Color(120, 230, 255), new Color(255, 230, 90)};
                for (int k = 0; k < 3; k++) particles.burst(p.x, p.y, 20, 200, c[k], Particle.Kind.POP, 5);
            }
            if (!s.finished && s.lap >= TOTAL_LAPS) {
                s.finished = true;
                s.finishTime = raceTime;
                if (firstFinish < 0) firstFinish = raceTime;
            }
        }
        if ((a.finished && b.finished) || (firstFinish > 0 && raceTime - firstFinish > 10)) state = State.FINISHED;
    }

    private void coast(Skater s) {
        s.speed *= 0.97;
        s.vx *= 0.97;
        s.vy *= 0.97;
        s.boosting = false;
        s.grinding = false;
    }

    private void pedestrian(Skater s, Walker w) {
        if (!s.alive) return;
        for (int k = 0; k < (w.hasDog ? 2 : 1); k++) {
            double wx = k == 0 ? w.x : w.dogX, wy = k == 0 ? w.y : w.dogY, r = k == 0 ? 8 : 6;
            double dx = s.x - wx, dy = s.y - wy, d = Math.hypot(dx, dy), min = Skater.RADIUS + r;
            if (d >= min || d < 1e-4) continue;
            s.x += dx / d * (min - d + 0.5);
            s.y += dy / d * (min - d + 0.5);
            if (w.cooldown > 0) continue;
            w.cooldown = 1.5;
            w.startled = 1.4;
            s.stumbleInto(wx, wy);
        }
    }

    private void collide(Skater a, Skater b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = Skater.RADIUS * 2;
        if (d >= min || d < 1e-4) return;
        double nx = dx / d, ny = dy / d, ov = (min - d) / 2 + 0.25;
        a.x -= nx * ov; a.y -= ny * ov;
        b.x += nx * ov; b.y += ny * ov;
        double vn = (b.vx - a.vx) * nx + (b.vy - a.vy) * ny;
        if (vn >= 0) return;
        double j = -vn * 0.9 / 2;
        a.vx -= nx * j; a.vy -= ny * j;
        b.vx += nx * j; b.vy += ny * j;
        double dmg = Math.max(0, -vn - 60) * 0.05;
        a.damage(dmg);
        b.damage(dmg);
        a.speed *= 0.92;
        b.speed *= 0.92;
        particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 6, 100, Color.WHITE, Particle.Kind.STAR, 3);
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
        drawSea(g);
        drawStringLights(g);
        drawFerrisWheel(g);
        for (Walker w : walkers) w.draw(g, time);
        particles.draw(g);
        for (Skater s : skaters) s.draw(g, time);
        drawPalms(g);
        drawGulls(g);
        g.setPaint(new GradientPaint(0, 0, new Color(255, 120, 60, 40), 0, H, new Color(90, 30, 110, 70)));
        g.fillRect(0, 0, W, H);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }

    private void drawSea(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(250, 120, 80), 0, 46, new Color(255, 180, 110)));
        g.fillRect(0, 0, W, 46);
        double sunX = 1000, sunY = 46;
        g.setPaint(new RadialGradientPaint(new Point2D.Double(sunX, sunY), 110f, new float[]{0f, 0.3f, 1f},
                new Color[]{new Color(255, 245, 200), new Color(255, 170, 90, 180), new Color(255, 140, 80, 0)}));
        g.fill(new Ellipse2D.Double(sunX - 110, sunY - 110, 220, 220));
        g.setColor(new Color(255, 236, 180));
        g.fill(new Arc2D.Double(sunX - 36, sunY - 36, 72, 72, 0, 180, Arc2D.PIE));
        g.setPaint(new GradientPaint(0, 46, new Color(120, 70, 140), 0, SHORE, new Color(70, 110, 160)));
        g.fillRect(0, 46, W, SHORE - 46);
        for (int y = 50; y < SHORE; y += 5) {
            double w = 40 + (y - 46) * 1.4;
            double wob = Math.sin(time * 2 + y * 0.6) * 10;
            g.setColor(new Color(255, 210, 140, (int) Util.clamp(190 - (y - 46) * 2, 30, 190)));
            g.fill(new Rectangle2D.Double(sunX - w / 2 + wob, y, w * (0.5 + 0.5 * Math.abs(Math.sin(time + y))), 2));
        }
        g.setStroke(new BasicStroke(1.5f));
        for (int k = 0; k < 5; k++) {
            double yy = 60 + k * 12;
            Path2D.Double p = new Path2D.Double();
            for (int x = 0; x <= W; x += 10) {
                double y = yy + Math.sin(x * 0.03 + time * (1 + k * 0.3) + k) * 2;
                if (x == 0) p.moveTo(x, y); else p.lineTo(x, y);
            }
            g.setColor(new Color(255, 200, 170, 50));
            g.draw(p);
        }
        double surge = Math.sin(time * 0.9) * 6;
        Path2D.Double foam = new Path2D.Double();
        foam.moveTo(0, SHORE + surge);
        for (int x = 0; x <= W; x += 12) foam.lineTo(x, SHORE + surge + Math.sin(x * 0.04 + time * 1.7) * 4);
        foam.lineTo(W, SHORE - 14);
        foam.lineTo(0, SHORE - 14);
        foam.closePath();
        g.setColor(new Color(250, 240, 235, 170));
        g.fill(foam);
        g.setStroke(new BasicStroke(1f));
    }

    private void drawStringLights(Graphics2D g) {
        int n = track.centerline.size();
        Color[] bulbs = {new Color(255, 220, 120), new Color(255, 120, 160), new Color(120, 220, 255)};
        for (int i = 0; i < n; i += 9) {
            for (double side : new double[]{1, -1}) {
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 9));
                double tw = 0.6 + 0.4 * Math.sin(time * 4 + i * 0.7 + side);
                Color c = bulbs[(i / 9) % 3];
                g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) (60 * tw)));
                g.fill(new Ellipse2D.Double(p.x - 6, p.y - 6, 12, 12));
                g.setColor(Util.mix(c.darker(), c, tw));
                g.fill(new Ellipse2D.Double(p.x - 2, p.y - 2, 4, 4));
            }
        }
    }

    private void drawFerrisWheel(Graphics2D g) {
        double cx = WHEEL_X, cy = WHEEL_Y, R = WHEEL_R;
        g.setColor(new Color(0, 0, 0, 50));
        g.fill(new Ellipse2D.Double(cx - R * 0.9 + 30, cy + R - 10, R * 1.8, 30));
        g.setColor(new Color(60, 50, 80));
        g.setStroke(new BasicStroke(5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(cx, cy, cx - 55, cy + R + 8));
        g.draw(new Line2D.Double(cx, cy, cx + 55, cy + R + 8));
        double rot = time * 0.25;
        g.setStroke(new BasicStroke(3f));
        g.setColor(new Color(240, 230, 250));
        g.draw(new Ellipse2D.Double(cx - R, cy - R, R * 2, R * 2));
        g.setStroke(new BasicStroke(1.2f));
        g.draw(new Ellipse2D.Double(cx - R * 0.8, cy - R * 0.8, R * 1.6, R * 1.6));
        int spokes = 12;
        Color[] cabins = {new Color(250, 90, 120), new Color(80, 190, 230), new Color(250, 210, 70), new Color(140, 220, 120)};
        for (int k = 0; k < spokes; k++) {
            double a = rot + k * Math.PI * 2 / spokes;
            double ex = cx + Math.cos(a) * R, ey = cy + Math.sin(a) * R;
            g.setColor(new Color(220, 210, 235));
            g.draw(new Line2D.Double(cx, cy, ex, ey));
            double blink = 0.5 + 0.5 * Math.sin(time * 5 + k);
            g.setColor(new Color(255, 240, 160, (int) (120 + 135 * blink)));
            g.fill(new Ellipse2D.Double(cx + Math.cos(a) * R * 0.8 - 2, cy + Math.sin(a) * R * 0.8 - 2, 4, 4));
            double sway = Math.sin(time * 1.5 + k) * 2;
            g.setColor(new Color(60, 50, 70));
            g.draw(new Line2D.Double(ex, ey, ex + sway, ey + 6));
            g.setColor(cabins[k % cabins.length]);
            g.fill(new RoundRectangle2D.Double(ex - 7 + sway, ey + 5, 14, 11, 5, 5));
            g.setColor(new Color(255, 250, 220, 200));
            g.fill(new Rectangle2D.Double(ex - 4 + sway, ey + 7, 8, 3));
        }
        g.setColor(new Color(250, 220, 120));
        g.fill(new Ellipse2D.Double(cx - 7, cy - 7, 14, 14));
        g.setStroke(new BasicStroke(1f));
        g.setColor(new Color(255, 230, 240));
        g.setFont(new Font("SansSerif", Font.BOLD, 12));
        g.drawString("PIER PARK", (int) cx - 32, (int) (cy + R + 30));
    }

    private void drawPalms(Graphics2D g) {
        for (double[] p : palms) {
            double sway = Math.sin(time * 1.1 + p[2]) * 0.1, s = p[3];
            g.setColor(new Color(60, 30, 40, 70));
            g.fill(new Ellipse2D.Double(p[0] + 4, p[1] + 6, 46 * s, 20 * s));
            for (int k = 0; k < 8; k++) {
                AffineTransform old = g.getTransform();
                g.translate(p[0], p[1]);
                g.rotate(k * Math.PI / 4 + sway + p[2]);
                Path2D.Double leaf = new Path2D.Double();
                leaf.moveTo(0, 0);
                leaf.quadTo(14 * s, -8 * s, 30 * s, 3 * s);
                leaf.quadTo(14 * s, 5 * s, 0, 0);
                g.setColor(k % 2 == 0 ? new Color(40, 100, 70) : new Color(60, 130, 80));
                g.fill(leaf);
                g.setTransform(old);
            }
            g.setColor(new Color(120, 80, 50));
            g.fill(new Ellipse2D.Double(p[0] - 4, p[1] - 4, 8, 8));
        }
    }

    private void drawGulls(Graphics2D g) {
        g.setColor(new Color(60, 40, 60));
        g.setStroke(new BasicStroke(1.6f));
        for (double[] gl : gulls) {
            double flap = Math.sin(time * 6 + gl[3]) * 4;
            Path2D.Double p = new Path2D.Double();
            p.moveTo(gl[0] - 8, gl[1] + flap * 0.5);
            p.quadTo(gl[0] - 4, gl[1] - 4 - flap, gl[0], gl[1]);
            p.quadTo(gl[0] + 4, gl[1] - 4 - flap, gl[0] + 8, gl[1] + flap * 0.5);
            g.draw(p);
        }
        g.setStroke(new BasicStroke(1f));
    }

    private void centerText(Graphics2D g, String s, int y, Color c) {
        FontMetrics fm = g.getFontMetrics();
        int x = (W - fm.stringWidth(s)) / 2;
        g.setColor(new Color(60, 10, 50, 170));
        g.drawString(s, x + 3, y + 3);
        g.setColor(c);
        g.drawString(s, x, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setColor(new Color(50, 10, 50, 150));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 70));
        centerText(g, "BOARDWALK INLINE RUSH", 210, Util.mix(new Color(255, 120, 170), new Color(255, 220, 120), 0.5 + 0.5 * Math.sin(time * 2)));
        g.setFont(new Font("SansSerif", Font.PLAIN, 20));
        centerText(g, "Extreme Sports Racing #16  ·  Sunset Pier Edition", 254, new Color(255, 230, 220));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        centerText(g, "[1] Two Players        [2] vs Computer", 345, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        centerText(g, "P1: W A S D + SPACE boost     P2: Arrows + ENTER boost", 400, new Color(255, 236, 240));
        centerText(g, "Hold BOOST while riding a steel rail to GRIND: big speed and boost refill.", 446, new Color(150, 230, 255));
        centerText(g, "Mind the strollers and dog walkers - bump one and you stumble. 3 laps.", 474, new Color(255, 236, 240));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 120));
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        centerText(g, txt, H / 2 + 40, new Color(255, 200, 220));
    }

    private void drawHud(Graphics2D g) {
        if (skaters.size() < 2) return;
        Skater a = skaters.get(0), b = skaters.get(1);
        drawPanel(g, a, 14, "P1");
        drawPanel(g, b, W - 254, vsAI ? "CPU" : "P2");
        g.setColor(new Color(50, 10, 50, 170));
        g.fillRoundRect(W / 2 - 140, 8, 280, 50, 20, 20);
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        centerText(g, String.format("%02d:%05.2f", (int) (raceTime / 60), raceTime % 60), 34, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 13));
        String lead = a.unwrappedDistance >= b.unwrappedDistance ? "P1" : (vsAI ? "CPU" : "P2");
        centerText(g, "LEADER " + lead, 51, new Color(255, 200, 220));
    }

    private void drawPanel(Graphics2D g, Skater s, int x, String tag) {
        g.setColor(new Color(50, 10, 50, 170));
        g.fillRoundRect(x, 8, 240, 78, 18, 18);
        g.setColor(s.shirt);
        g.fillRoundRect(x, 8, 9, 78, 8, 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        String lapTxt = s.finished ? String.format("DONE %.2fs", s.finishTime) : "LAP " + Math.min(s.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(tag + "  " + lapTxt, x + 18, 28);
        g.setFont(new Font("Monospaced", Font.PLAIN, 12));
        g.drawString(String.format("%3d km/h", (int) (Math.hypot(s.vx, s.vy) * 0.18)), x + 168, 28);
        g.setColor(new Color(40, 20, 40));
        g.fillRect(x + 18, 38, 210, 8);
        g.fillRect(x + 18, 52, 210, 8);
        double hp = Util.clamp(s.health / 100, 0, 1);
        g.setColor(Util.mix(new Color(230, 50, 80), new Color(80, 220, 160), hp));
        g.fillRect(x + 18, 38, (int) (210 * hp), 8);
        g.setColor(new Color(120, 220, 255));
        g.fillRect(x + 18, 52, (int) (210 * Util.clamp(s.boostFuel / 100, 0, 1)), 8);
        g.setFont(new Font("Monospaced", Font.BOLD, 11));
        if (s.grinding) {
            g.setColor(new Color(255, 220, 90));
            g.drawString(String.format("GRINDING! %.1fs", s.grindTime), x + 18, 78);
        } else if (s.stumble > 0) {
            g.setColor(new Color(255, 120, 140));
            g.drawString("STUMBLE!", x + 18, 78);
        } else {
            g.setColor(new Color(220, 190, 220));
            g.drawString("ENERGY / BOOST   bumps " + s.stumbles, x + 18, 78);
        }
    }

    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(50, 10, 50, 170));
        g.fillRect(0, 0, W, H);
        Skater a = skaters.get(0), b = skaters.get(1);
        String winner;
        if (a.finished && (!b.finished || a.finishTime <= b.finishTime)) winner = "PLAYER 1";
        else if (b.finished) winner = vsAI ? "COMPUTER" : "PLAYER 2";
        else winner = "NOBODY";
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 64));
        centerText(g, "SUNSET FINISH!", H / 2 - 80, new Color(255, 180, 200));
        g.setFont(new Font("SansSerif", Font.BOLD, 32));
        centerText(g, "WINNER: " + winner, H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        centerText(g, String.format("P1 %s   |   %s %s", a.finished ? String.format("%.2fs", a.finishTime) : "DNF",
                vsAI ? "CPU" : "P2", b.finished ? String.format("%.2fs", b.finishTime) : "DNF"), H / 2 + 25, new Color(255, 230, 240));
        centerText(g, "R = rematch    M = menu    ESC = quit", H / 2 + 70, new Color(150, 230, 255));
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
                else if (code == KeyEvent.VK_M) { state = State.MENU; skaters.clear(); }
            }
        }
        if (code == KeyEvent.VK_ESCAPE) System.exit(0);
    }

    @Override
    public void keyReleased(KeyEvent e) { keys.remove(e.getKeyCode()); }

    @Override
    public void keyTyped(KeyEvent e) {}
}
