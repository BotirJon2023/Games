import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;

public class ExtremeSportsRacingGame {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Motocross Mayhem — Extreme Sports Racing");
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
    double throttle;
    double steer;
    boolean boost;
}

class Particle {
    enum Kind { DUST, SMOKE, SPARK, CLOD, CONFETTI }

    double x, y, vx, vy, life, maxLife, size, growth, rot, spin;
    final Color color;
    final Kind kind;

    Particle(double x, double y, double vx, double vy, double life, double size, double growth, Color color, Kind kind) {
        this.x = x; this.y = y; this.vx = vx; this.vy = vy;
        this.life = life; this.maxLife = life;
        this.size = size; this.growth = growth;
        this.color = color; this.kind = kind;
        this.rot = Math.random() * Math.PI * 2;
        this.spin = (Math.random() - 0.5) * 12;
    }

    boolean update(double dt) {
        x += vx * dt;
        y += vy * dt;
        double drag = kind == Kind.CLOD ? 0.93 : kind == Kind.CONFETTI ? 0.985 : 0.965;
        double d = Math.pow(drag, dt * 60);
        vx *= d; vy *= d;
        if (kind == Kind.CONFETTI) vy += 50 * dt;
        rot += spin * dt;
        size = Math.max(0.4, size + growth * dt);
        life -= dt;
        return life > 0;
    }

    double alpha() { return Util.clamp(life / maxLife, 0, 1); }
}

class ParticleSystem {
    private final List<Particle> particles = new ArrayList<>();

    synchronized void add(Particle p) {
        if (particles.size() < 1800) particles.add(p);
    }

    synchronized void update(double dt) {
        particles.removeIf(p -> !p.update(dt));
    }

    synchronized void draw(Graphics2D g) {
        for (Particle p : particles) {
            double a = p.alpha();
            g.setColor(Util.alpha(p.color, p.color.getAlpha() * a));
            double s = p.size;
            if (p.kind == Particle.Kind.CONFETTI || p.kind == Particle.Kind.CLOD) {
                AffineTransform old = g.getTransform();
                g.translate(p.x, p.y);
                g.rotate(p.rot);
                g.fill(new Rectangle2D.Double(-s / 2, -s / 3, s, s * 0.66));
                g.setTransform(old);
            } else {
                g.fill(new Ellipse2D.Double(p.x - s / 2, p.y - s / 2, s, s));
            }
        }
    }

    void burst(double x, double y, int count, double speed, Color c, Particle.Kind kind, double size, double life) {
        for (int i = 0; i < count; i++) {
            double a = Math.random() * Math.PI * 2;
            double sp = speed * (0.3 + Math.random() * 0.7);
            add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, life * (0.6 + Math.random() * 0.6),
                    size * (0.6 + Math.random() * 0.8), size * 1.5, c, kind));
        }
    }
}

class Track {
    final List<Point2D.Double> centerline;
    final List<Point2D.Double> normals = new ArrayList<>();
    final double[] cumulativeLength;
    final boolean[] curve;
    final double totalLength, halfWidth, trackWidth;
    final double innerSign;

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
            double tx = next.x - prev.x, ty = next.y - prev.y, len = Math.hypot(tx, ty);
            if (len < 1e-6) len = 1;
            normals.add(new Point2D.Double(-ty / len, tx / len));
            Point2D.Double a = centerline.get(i);
            area += a.x * next.y - next.x * a.y;
        }

        innerSign = area > 0 ? 1.0 : -1.0;
        curve = new boolean[n];
        for (int i = 0; i < n; i++) {
            double a1 = tangentAngle((i - 4 + n) % n), a2 = tangentAngle((i + 4) % n);
            curve[i] = Math.abs(Util.normalizeAngle(a2 - a1)) > 0.07;
        }
    }

    private static List<Point2D.Double> resample(List<Point2D.Double> raw, int samples) {
        int n = raw.size();
        double[] cum = new double[n + 1];
        for (int i = 0; i < n; i++) cum[i + 1] = cum[i] + raw.get(i).distance(raw.get((i + 1) % n));
        double total = cum[n];
        List<Point2D.Double> out = new ArrayList<>();
        int seg = 0;
        for (int k = 0; k < samples; k++) {
            double target = total * k / samples;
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
        Point2D.Double a = centerline.get((i - 1 + n) % n), b = centerline.get((i + 1) % n);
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

    Shape roadShape() {
        return new BasicStroke((float) trackWidth, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(offsetPath(0));
    }
}

class Ramp {
    final int index;
    final double s, x, y, ang, width;

    Ramp(Track t, int index) {
        this.index = index;
        this.s = t.cumulativeLength[index];
        Point2D.Double p = t.centerline.get(index);
        this.x = p.x; this.y = p.y;
        this.ang = t.tangentAngle(index);
        this.width = t.trackWidth - 6;
    }

    void draw(Graphics2D g) {
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.rotate(ang);
        double hw = width / 2;
        g.setPaint(new GradientPaint(-46, 0, new Color(120, 78, 44), 0, 0, new Color(214, 166, 112)));
        g.fill(new Rectangle2D.Double(-46, -hw, 46, width));
        g.setPaint(new GradientPaint(0, 0, new Color(92, 58, 32), 20, 0, new Color(138, 94, 56)));
        g.fill(new Rectangle2D.Double(0, -hw, 20, width));
        g.setColor(new Color(240, 210, 160));
        g.setStroke(new BasicStroke(3));
        g.draw(new Line2D.Double(0, -hw, 0, hw));
        g.setColor(new Color(255, 214, 40, 210));
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        for (int k = -1; k <= 1; k++) {
            double cy = k * hw * 0.55;
            g.draw(new Line2D.Double(-34, cy - 7, -24, cy));
            g.draw(new Line2D.Double(-34, cy + 7, -24, cy));
        }
        g.setStroke(new BasicStroke(1));
        g.setTransform(old);
    }
}

class Obstacle {
    enum Kind { HAY, TIRES }

    final Kind kind;
    final double x, y, radius, rot;

    Obstacle(Kind kind, double x, double y, double radius, double rot) {
        this.kind = kind; this.x = x; this.y = y; this.radius = radius; this.rot = rot;
    }

    void draw(Graphics2D g) {
        AffineTransform old = g.getTransform();
        g.translate(x, y);
        g.setColor(new Color(0, 0, 0, 50));
        g.fill(new Ellipse2D.Double(-radius + 4, -radius + 5, radius * 2, radius * 2));
        g.rotate(rot);
        if (kind == Kind.HAY) {
            g.setColor(new Color(226, 190, 96));
            g.fill(new RoundRectangle2D.Double(-radius * 1.2, -radius * 0.8, radius * 2.4, radius * 1.6, 6, 6));
            g.setColor(new Color(186, 148, 64));
            for (int i = -2; i <= 2; i++) g.draw(new Line2D.Double(-radius * 1.1, i * radius * 0.28, radius * 1.1, i * radius * 0.28 + 2));
            g.setColor(new Color(160, 60, 40));
            g.fill(new Rectangle2D.Double(-radius * 0.5, -radius * 0.8, 3, radius * 1.6));
            g.fill(new Rectangle2D.Double(radius * 0.4, -radius * 0.8, 3, radius * 1.6));
        } else {
            for (int k = 0; k < 3; k++) {
                double r = radius - k * 3;
                g.setColor(k % 2 == 0 ? new Color(30, 30, 34) : new Color(55, 55, 60));
                g.fill(new Ellipse2D.Double(-r, -r - k * 2, r * 2, r * 2));
            }
            g.setColor(new Color(240, 240, 240));
            g.fill(new Ellipse2D.Double(-radius * 0.35, -radius * 0.35 - 4, radius * 0.7, radius * 0.7));
            g.setColor(new Color(220, 40, 40));
            g.fill(new Ellipse2D.Double(-radius * 0.2, -radius * 0.2 - 4, radius * 0.4, radius * 0.4));
        }
        g.setTransform(old);
    }
}

class Crowd {
    private final double[] px, py, phase, speed;
    private final Color[] shirt, skin;

    Crowd(Random r, int width) {
        List<double[]> pts = new ArrayList<>();
        int[] rows = {66, 88, 110, 132};
        for (int ri = 0; ri < rows.length; ri++) {
            for (double x = 14 + ri * 5; x < width - 10; x += 13 + r.nextInt(4)) {
                if (r.nextDouble() < 0.88) pts.add(new double[]{x, rows[ri] + r.nextInt(4)});
            }
        }
        int n = pts.size();
        px = new double[n]; py = new double[n]; phase = new double[n]; speed = new double[n];
        shirt = new Color[n]; skin = new Color[n];
        Color[] shirts = {new Color(230, 60, 50), new Color(40, 110, 220), new Color(250, 200, 40), new Color(250, 250, 250),
                new Color(30, 170, 90), new Color(240, 120, 20), new Color(140, 60, 200), new Color(20, 20, 30)};
        Color[] skins = {new Color(250, 215, 180), new Color(210, 160, 120), new Color(150, 100, 70), new Color(100, 66, 44)};
        for (int i = 0; i < n; i++) {
            px[i] = pts.get(i)[0]; py[i] = pts.get(i)[1];
            phase[i] = r.nextDouble() * 10; speed[i] = 4 + r.nextDouble() * 4;
            shirt[i] = shirts[r.nextInt(shirts.length)];
            skin[i] = skins[r.nextInt(skins.length)];
        }
    }

    void draw(Graphics2D g, double t, double excitement) {
        for (int i = 0; i < px.length; i++) {
            double bob = Math.sin(t * speed[i] + phase[i]) * (0.8 + excitement * 3.2);
            double x = px[i], y = py[i] + Math.min(0, bob);
            g.setColor(shirt[i]);
            g.fill(new RoundRectangle2D.Double(x - 5, y - 2, 10, 12, 5, 5));
            if (excitement > 0.4 && i % 3 == 0) {
                g.setStroke(new BasicStroke(2));
                g.draw(new Line2D.Double(x - 4, y, x - 7, y - 9 + bob));
                g.draw(new Line2D.Double(x + 4, y, x + 7, y - 9 + bob));
                g.setStroke(new BasicStroke(1));
            }
            g.setColor(skin[i]);
            g.fill(new Ellipse2D.Double(x - 4, y - 9, 8, 8));
        }
    }
}

class Bike {
    double rescueTimer;
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true;
    double respawnTimer;
    int lap, idx;
    double lastArcLen, unwrappedDistance;
    boolean finished, justLapped;
    double finishTime = -1;
    double spinTimer;

    boolean airborne;
    double z, airTimer, airDuration, airPeak;
    double wobbleTimer, wheelPhase;
    String msg = "";
    double msgTimer;
    Color msgColor = Color.WHITE;
    int jumps, perfects;
    double fenceCooldown, bumpCooldown, ghostTimer;

    final Color bodyColor, trimColor, jerseyColor;
    final String label;
    private final ParticleSystem particles;
    private double dustTimer;

    static final double MAX_SPEED = 400, MAX_REVERSE = -120, ACCEL = 290, BRAKE = 520, FRICTION = 140;
    static final double TURN_RATE = 3.1, GRIP = 7.0, BOOST_MULT = 1.5, RADIUS = 14;

    Bike(double x, double y, double angle, Color body, Color trim, Color jersey, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.bodyColor = body; this.trimColor = trim; this.jerseyColor = jersey;
        this.label = label; this.particles = ps;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track, List<Ramp> ramps, double time) {
        justLapped = false;
        if (msgTimer > 0) msgTimer -= dt;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        idx = track.nearestIndex(x, y);
        double off = track.lateralOffset(idx, x, y);
        boolean onTrack = Math.abs(off) < track.halfWidth;

        if (airborne) {
            airTimer += dt;
            double tau = Util.clamp(airTimer / airDuration, 0, 1);
            z = 4 * airPeak * tau * (1 - tau);
            angle += in.steer * 2.4 * dt;
            boosting = false;
            x += vx * dt;
            y += vy * dt;
            if (tau >= 1) land();
        } else {
            if (spinTimer > 0) {
                spinTimer -= dt;
                angle += 7 * dt;
                speed *= Math.pow(0.95, dt * 60);
            } else {
                applyControls(dt, in, onTrack, time);
            }
            boolean berm = track.curve[idx] && off * -track.innerSign > track.halfWidth * 0.35
                    && Math.abs(off) < track.halfWidth + 6;
            double gripNow = GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 3.0;
            if (berm) gripNow *= 1.8;
            if (wobbleTimer > 0) gripNow *= 0.45;
            if (!onTrack) gripNow *= 0.8;
            gripNow = Math.max(1.5, gripNow);
            double blend = Util.clamp(gripNow * dt, 0, 1);
            vx += (Math.cos(angle) * speed - vx) * blend;
            vy += (Math.sin(angle) * speed - vy) * blend;
            x += vx * dt;
            y += vy * dt;
            if (berm && Math.abs(speed) > 160 && Math.random() < 0.5) {
                Point2D.Double o = track.pointAtOffset(idx, -track.innerSign * (track.halfWidth - 4));
                particles.add(new Particle(o.x, o.y, -track.normals.get(idx).x * track.innerSign * 60, -track.normals.get(idx).y * track.innerSign * 60,
                        0.5, 5, 10, new Color(190, 140, 90, 150), Particle.Kind.DUST));
            }
        }
        if (wobbleTimer > 0) wobbleTimer -= dt;
        if (fenceCooldown > 0) fenceCooldown -= dt;
        if (bumpCooldown > 0) bumpCooldown -= dt;
        if (ghostTimer > 0) ghostTimer -= dt;

        idx = track.nearestIndex(x, y);
        double s = track.cumulativeLength[idx];
        double prevS = lastArcLen;
        double delta = s - lastArcLen;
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

        if (!airborne) {
            for (Ramp r : ramps) {
                if (prevS < r.s && s >= r.s && s - prevS < 80
                        && Math.abs(track.lateralOffset(r.index, x, y)) < track.halfWidth) {
                    launch();
                    break;
                }
            }
        }

        if (boosting) boostFuel = Math.max(0, boostFuel - 42 * dt);
        else boostFuel = Math.min(100, boostFuel + 13 * dt);
        wheelPhase += speed * dt * 0.25;
        emitDust(dt, onTrack);
    }

    private void applyControls(double dt, InputState in, boolean onTrack, double time) {
        boosting = in.boost && boostFuel > 5 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1) * (onTrack ? 1 : 0.6) * (wobbleTimer > 0 ? 0.7 : 1);
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? BOOST_MULT : 1) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.6) * dt;
        else if (speed > 0) speed = Math.max(0, speed - FRICTION * dt);
        else speed = Math.min(0, speed + FRICTION * dt);
        if (!onTrack && speed > 0) speed = Math.max(0, speed - FRICTION * 1.3 * dt);
        if (speed > top) speed = Math.max(top, speed - BRAKE * 0.8 * dt);
        speed = Math.max(MAX_REVERSE, speed);
        double speedFactor = Util.clamp(Math.abs(speed) / MAX_SPEED, 0.35, 1.0);
        double steer = in.steer;
        if (wobbleTimer > 0) steer += Math.sin(time * 23) * 0.6;
        angle += steer * TURN_RATE * dt * speedFactor * (speed < 0 ? -1 : 1);
    }

    private void launch() {
        double spd = Math.hypot(vx, vy);
        if (spd < 110) return;
        airborne = true;
        airTimer = 0;
        airDuration = 0.32 + Util.clamp(spd / MAX_SPEED, 0, 1.2) * 0.3;
        airPeak = 12 + spd * 0.05;
        jumps++;
        for (int i = 0; i < 10; i++) {
            particles.add(new Particle(x, y, -vx * 0.2 + (Math.random() - 0.5) * 90, -vy * 0.2 + (Math.random() - 0.5) * 90,
                    0.6, 3 + Math.random() * 3, 0, new Color(110, 70, 40), Particle.Kind.CLOD));
        }
    }

    private void land() {
        airborne = false;
        z = 0;
        double spd = Math.hypot(vx, vy);
        double diff = Math.abs(Util.normalizeAngle(angle - Math.atan2(vy, vx)));
        int puffs = 14 + (int) (spd / 25);
        for (int i = 0; i < puffs; i++) {
            double a = Math.random() * Math.PI * 2;
            double sp = 40 + Math.random() * 120;
            particles.add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.6 + Math.random() * 0.6,
                    8 + Math.random() * 8, 22, new Color(205, 160, 110, 170), Particle.Kind.DUST));
        }
        if (diff > 0.55) {
            damage(8 + diff * 16);
            wobbleTimer = 1.4;
            speed *= 0.45;
            vx *= 0.6; vy *= 0.6;
            if (diff > 1.3) spinOut(0.6);
            say("SKETCHY LANDING!", new Color(255, 80, 60));
        } else if (diff < 0.2) {
            boostFuel = Math.min(100, boostFuel + 18);
            perfects++;
            say("PERFECT LANDING +BOOST", new Color(120, 255, 140));
        } else {
            wobbleTimer = 0.35;
            say("WHIP IT!", new Color(255, 230, 120));
        }
        speed = Math.max(speed, 0) > 0 ? Math.min(speed, spd) : speed;
    }

    private void say(String m, Color c) { msg = m; msgColor = c; msgTimer = 1.4; }

    private void emitDust(double dt, boolean onTrack) {
        dustTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (airborne || spd < 30 || dustTimer > 0) return;
        dustTimer = onTrack ? 0.045 : 0.03;
        double rx = x - Math.cos(angle) * 16, ry = y - Math.sin(angle) * 16;
        Color c = onTrack ? new Color(196, 150, 104, 130) : new Color(110, 150, 70, 140);
        particles.add(new Particle(rx + (Math.random() - 0.5) * 6, ry + (Math.random() - 0.5) * 6,
                -vx * 0.15 + (Math.random() - 0.5) * 30, -vy * 0.15 + (Math.random() - 0.5) * 30,
                0.5 + Math.random() * 0.4, 5 + Math.random() * 5, 14, c, Particle.Kind.DUST));
        if (speed > 120 && Math.random() < 0.6) {
            particles.add(new Particle(rx, ry, -vx * 0.5 + (Math.random() - 0.5) * 80, -vy * 0.5 + (Math.random() - 0.5) * 80,
                    0.45, 2.5 + Math.random() * 2, 0, onTrack ? new Color(100, 64, 36) : new Color(70, 110, 40), Particle.Kind.CLOD));
        }
        if (boosting) {
            particles.add(new Particle(rx, ry + 3, -vx * 0.3, -vy * 0.3, 0.3, 7, 10, new Color(255, 150, 40, 220), Particle.Kind.SPARK));
            particles.add(new Particle(rx, ry + 3, -vx * 0.2, -vy * 0.2, 0.7, 6, 18, new Color(90, 90, 90, 110), Particle.Kind.SMOKE));
        }
    }

    void damage(double amount) {
        if (!alive) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            airborne = false;
            z = 0;
            respawnTimer = 2.0;
            particles.burst(x, y, 26, 170, new Color(255, 130, 40), Particle.Kind.SMOKE, 6, 0.9);
            particles.burst(x, y, 14, 140, new Color(60, 60, 60), Particle.Kind.CLOD, 4, 0.8);
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 70;
        speed = 0; vx = 0; vy = 0;
        wobbleTimer = 0; spinTimer = 0;
        ghostTimer = 1.8;
        int i = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(i);
        x = p.x; y = p.y;
        angle = track.tangentAngle(i);
    }

    void spinOut(double t) { spinTimer = Math.max(spinTimer, t); }

    void drawShadow(Graphics2D g) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        g.translate(x + z * 0.8, y + z * 1.1);
        g.rotate(angle);
        double s = 1 - Util.clamp(z / 120, 0, 0.4);
        g.setColor(new Color(50, 30, 15, airborne ? 70 : 95));
        g.fill(new Ellipse2D.Double(-22 * s, -8 * s, 44 * s, 16 * s));
        g.setTransform(old);
    }

    void draw(Graphics2D g, double time) {
        if (!alive) return;
        if (ghostTimer > 0 && ((int) (time * 12)) % 2 == 0) return;
        AffineTransform old = g.getTransform();
        g.translate(x, y - z * 0.3);
        g.rotate(angle);
        double sc = 1 + z / 50.0;
        g.scale(sc, sc);
        if (wobbleTimer > 0) g.rotate(Math.sin(time * 28) * 0.2 * Math.min(1, wobbleTimer));

        if (boosting) {
            g.setColor(new Color(255, 170, 50, 200));
            g.fill(new Ellipse2D.Double(-34, 3, 16, 7));
            g.setColor(new Color(255, 250, 200, 220));
            g.fill(new Ellipse2D.Double(-28, 4.5, 8, 4));
        }

        drawWheel(g, -24, 15);
        drawWheel(g, 9, 14);

        g.setColor(new Color(200, 200, 210));
        g.setStroke(new BasicStroke(2));
        g.draw(new Line2D.Double(9, -3, 15, -2.5));
        g.draw(new Line2D.Double(9, 3, 15, 2.5));

        g.setColor(trimColor);
        g.fill(new RoundRectangle2D.Double(-26, -2.5, 14, 5, 4, 4));
        g.setColor(bodyColor);
        Path2D.Double body = new Path2D.Double();
        body.moveTo(-14, -4); body.lineTo(4, -6); body.lineTo(10, -3); body.lineTo(10, 3); body.lineTo(4, 6); body.lineTo(-14, 4);
        body.closePath();
        g.fill(body);
        g.setColor(new Color(40, 40, 46));
        g.fill(new RoundRectangle2D.Double(-15, -3, 11, 6, 3, 3));

        g.setColor(new Color(250, 250, 250));
        g.fill(new Ellipse2D.Double(10, -5, 6, 10));

        g.setColor(new Color(30, 30, 30));
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(7, -11, 7, 11));

        g.setColor(jerseyColor);
        g.fill(new Ellipse2D.Double(-10, -7, 13, 14));
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(-1, -5, 6, -10));
        g.draw(new Line2D.Double(-1, 5, 6, 10));
        g.setStroke(new BasicStroke(1));
        g.setColor(bodyColor.darker());
        g.fill(new Ellipse2D.Double(-3, -5.5, 11, 11));
        g.setColor(trimColor);
        g.fill(new Rectangle2D.Double(-2, -1.5, 9, 3));
        g.setColor(new Color(30, 30, 40));
        g.fill(new Ellipse2D.Double(5, -3, 4, 6));
        g.setColor(Color.BLACK);
        g.setFont(new Font("SansSerif", Font.BOLD, 7));
        g.rotate(Math.PI / 2);
        g.drawString(label.length() > 1 ? label.substring(0, 1) : label, -2, -11);
        g.setTransform(old);

        double hp = Util.clamp(health / 100.0, 0, 1);
        int by = (int) (y - 30 - z);
        g.setColor(new Color(0, 0, 0, 120));
        g.fillRect((int) x - 17, by, 34, 5);
        g.setColor(hp > 0.5 ? new Color(90, 210, 90) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect((int) x - 16, by + 1, (int) (32 * hp), 3);
        if (msgTimer > 0) {
            g.setFont(new Font("SansSerif", Font.BOLD, 14));
            int w = g.getFontMetrics().stringWidth(msg);
            int my = (int) (by - 8 - (1.4 - msgTimer) * 18);
            g.setColor(new Color(0, 0, 0, (int) (160 * Util.clamp(msgTimer, 0, 1))));
            g.drawString(msg, (int) x - w / 2 + 1, my + 1);
            g.setColor(Util.alpha(msgColor, 255 * Util.clamp(msgTimer, 0, 1)));
            g.drawString(msg, (int) x - w / 2, my);
        }
    }

    private void drawWheel(Graphics2D g, double cx, double len) {
        g.setColor(new Color(24, 24, 26));
        g.fill(new RoundRectangle2D.Double(cx, -3.5, len, 7, 6, 6));
        g.setColor(new Color(80, 80, 86));
        for (int k = 0; k < 4; k++) {
            double px = cx + ((k * len / 4 + wheelPhase) % len + len) % len;
            g.fill(new Rectangle2D.Double(px, -3.5, 1.5, 7));
        }
    }
}

class AIDriver {
    private final Bike bike;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer;
    private double reverseSteer = 1;

    AIDriver(Bike bike, Track track) { this.bike = bike; this.track = track; }

    InputState think(double dt, List<Obstacle> obstacles, Bike rival, List<Ramp> ramps) {
        InputState in = new InputState();
        in.throttle = 1;
        if (bike.airborne) return in;
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            in.throttle = -1;
            in.steer = reverseSteer;
            return in;
        }
        stuckTimer = Math.abs(bike.speed) < 25 && bike.alive ? stuckTimer + dt : 0;
        if (stuckTimer > 1.2) { stuckTimer = 0; reverseTimer = 1.1; reverseSteer = -reverseSteer; }
        int n = track.size();
        int i = track.nearestIndex(bike.x, bike.y);
        Point2D.Double target = track.centerline.get((i + 18) % n);
        double diff = Util.normalizeAngle(Math.atan2(target.y - bike.y, target.x - bike.x) - bike.angle);
        if (rival.alive) {
            double dx = rival.x - bike.x, dy = rival.y - bike.y;
            if (Math.hypot(dx, dy) < 70) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - bike.angle);
                if (Math.abs(a) < 0.7) diff += a < 0 ? 0.6 : -0.6;
            }
        }
        for (Obstacle o : obstacles) {
            double dx = o.x - bike.x, dy = o.y - bike.y;
            if (Math.hypot(dx, dy) < 75) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - bike.angle);
                if (Math.abs(a) < 0.8) diff += a < 0 ? 0.5 : -0.5;
            }
        }
        double ahead = Math.abs(Util.normalizeAngle(track.tangentAngle((i + 60) % n) - track.tangentAngle(i)));

        boolean rampAhead = false;
        for (Ramp r : ramps) {
            double gap = r.s - track.cumulativeLength[i];
            if (gap < 0) gap += track.totalLength;
            if (gap < 170) {
                rampAhead = true;
                double lat = track.lateralOffset(r.index, bike.x, bike.y);
                diff = Util.normalizeAngle(track.tangentAngle(r.index) - bike.angle) - Util.clamp(lat * 0.006, -0.25, 0.25);
            }
        }
        in.steer = Util.clamp(diff * 1.8, -1, 1);
        in.throttle = Math.abs(diff) > 1.2 ? 0.2 : (ahead > 0.6 && bike.speed > 340 ? -1 : 1);
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && ahead < 0.4 && boostCooldown <= 0 && Math.random() < 0.02) boostCooldown = 2.5;
        in.boost = boostCooldown > 1.5 && !rampAhead;
        return in;
    }
}

class GamePanel extends JPanel implements Runnable, KeyListener {
    static final int W = 1280, H = 720, TOTAL_LAPS = 3;

    private enum State { MENU, COUNTDOWN, RACING, FINISHED }

    private volatile State state = State.MENU;
    private volatile boolean vsAI = true;
    private volatile boolean running = true;
    private Thread thread;
    private final Object lock = new Object();
    private final Set<Integer> keys = Collections.synchronizedSet(new HashSet<>());

    private final Track track;
    private final List<Ramp> ramps = new ArrayList<>();
    private final List<Obstacle> obstacles = new ArrayList<>();
    private final Crowd crowd;
    private volatile List<Bike> bikes = new ArrayList<>();
    private volatile ParticleSystem particles = new ParticleSystem();
    private volatile AIDriver ai;
    private volatile double countdownTimer, raceTime, time, finishGrace, excitement;
    private final BufferedImage staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
    private final double[] hazeX = {100, 600, 1000}, hazeY = {330, 520, 420};

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        track = new Track(stadium(640, 436, 300, 184), 720, 92);
        int n = track.size();

        ramps.add(new Ramp(track, (int) (n * 0.03)));
        ramps.add(new Ramp(track, (int) (n * 0.45)));
        Random r = new Random(11);
        for (int i = 0; i < n; i += 24) {
            if (r.nextDouble() < 0.55) {
                Point2D.Double p = track.pointAtOffset(i, track.innerSign * (track.halfWidth + 44 + r.nextInt(30)));
                obstacles.add(new Obstacle(Obstacle.Kind.HAY, p.x, p.y, 11, track.tangentAngle(i)));
            }
            if (track.curve[i] && r.nextDouble() < 0.45) {
                Point2D.Double p = track.pointAtOffset(i, -track.innerSign * (track.halfWidth + 72));
                if (p.y > 180 && p.y < 712 && p.x > 8 && p.x < 1272) obstacles.add(new Obstacle(Obstacle.Kind.TIRES, p.x, p.y, 12, 0));
            }
        }
        crowd = new Crowd(new Random(5), W);
        renderStaticLayer();
    }

    private static List<Point2D.Double> stadium(double cx, double cy, double halfStraight, double r) {
        List<Point2D.Double> pts = new ArrayList<>();
        for (double x = cx; x < cx + halfStraight; x += 10) pts.add(new Point2D.Double(x, cy + r));
        for (int k = 0; k <= 60; k++) {
            double a = Math.PI / 2 - Math.PI * k / 60.0;
            pts.add(new Point2D.Double(cx + halfStraight + r * Math.cos(a), cy + r * Math.sin(a)));
        }
        for (double x = cx + halfStraight - 10; x > cx - halfStraight; x -= 10) pts.add(new Point2D.Double(x, cy - r));
        for (int k = 0; k <= 60; k++) {
            double a = -Math.PI / 2 - Math.PI * k / 60.0;
            pts.add(new Point2D.Double(cx - halfStraight + r * Math.cos(a), cy + r * Math.sin(a)));
        }
        for (double x = cx - halfStraight + 10; x < cx; x += 10) pts.add(new Point2D.Double(x, cy + r));
        return pts;
    }

    private void renderStaticLayer() {
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 160, new Color(196, 146, 96), 0, H, new Color(170, 118, 72)));
        g.fillRect(0, 0, W, H);
        Random r = new Random(3);
        for (int i = 0; i < 4000; i++) {
            g.setColor(r.nextBoolean() ? new Color(150, 104, 62, 90) : new Color(226, 184, 136, 90));
            int s = 1 + r.nextInt(3);
            g.fillOval(r.nextInt(W), 150 + r.nextInt(H - 150), s, s);
        }

        Shape infield = track.offsetPath(track.innerSign * (track.halfWidth + 10));
        g.setColor(new Color(92, 160, 70));
        g.fill(infield);
        Shape oldClip = g.getClip();
        g.setClip(infield);
        g.setColor(new Color(110, 178, 84));
        for (int x = -400; x < W + 400; x += 60) {
            Path2D.Double stripe = new Path2D.Double();
            stripe.moveTo(x, 0); stripe.lineTo(x + 30, 0); stripe.lineTo(x + 30 + 300, H); stripe.lineTo(x + 300, H);
            stripe.closePath();
            g.fill(stripe);
        }
        g.setColor(new Color(255, 255, 255, 70));
        g.setStroke(new BasicStroke(8));
        g.drawOval(640 - 90, 436 - 90, 180, 180);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 64));
        g.drawString("MX", 640 - 50, 436 + 22);
        g.setClip(oldClip);

        Shape road = track.roadShape();
        g.setColor(new Color(0, 0, 0, 40));
        g.setStroke(new BasicStroke((float) track.trackWidth + 14, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(track.offsetPath(0));
        g.setColor(new Color(148, 96, 56));
        g.fill(road);
        g.setClip(road);
        for (int i = 0; i < 5000; i++) {
            g.setColor(r.nextBoolean() ? new Color(116, 72, 40, 110) : new Color(186, 134, 86, 110));
            int s = 1 + r.nextInt(4);
            g.fillOval(r.nextInt(W), r.nextInt(H), s, s);
        }
        g.setClip(oldClip);

        float[] dash = {22, 14};
        g.setStroke(new BasicStroke(3, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, dash, 0));
        g.setColor(new Color(100, 62, 34, 150));
        for (double o : new double[]{-24, -8, 10, 26}) g.draw(track.offsetPath(o));

        int n = track.size();
        for (int i = 0; i < n; i++) {
            if (!track.curve[i]) continue;
            Point2D.Double a = track.pointAtOffset(i, -track.innerSign * (track.halfWidth - 6));
            Point2D.Double b = track.pointAtOffset(i + 1, -track.innerSign * (track.halfWidth - 6));
            g.setStroke(new BasicStroke(16, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(120, 76, 42));
            g.draw(new Line2D.Double(a, b));
            g.setStroke(new BasicStroke(7, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.setColor(new Color(204, 152, 98));
            Point2D.Double a2 = track.pointAtOffset(i, -track.innerSign * (track.halfWidth - 10));
            Point2D.Double b2 = track.pointAtOffset(i + 1, -track.innerSign * (track.halfWidth - 10));
            g.draw(new Line2D.Double(a2, b2));
        }

        for (int i = 0; i < n; i += 9) {
            for (double side : new double[]{1, -1}) {
                Point2D.Double p = track.pointAtOffset(i, side * (track.halfWidth + 3));
                g.setColor((i / 9) % 2 == 0 ? new Color(30, 90, 220) : Color.WHITE);
                g.fill(new Ellipse2D.Double(p.x - 3, p.y - 3, 6, 6));
            }
        }
        for (int i = 0; i < n; i += 6) {
            Point2D.Double p = track.pointAtOffset(i, -track.innerSign * (track.halfWidth + 44));
            if (p.y < 168) continue;
            g.setColor(new Color(28, 28, 30));
            g.fill(new Ellipse2D.Double(p.x - 6, p.y - 6, 12, 12));
            g.setColor((i / 6) % 2 == 0 ? new Color(230, 50, 40) : new Color(250, 250, 250));
            g.fill(new Ellipse2D.Double(p.x - 3, p.y - 3, 6, 6));
        }

        Point2D.Double s1 = track.pointAtOffset(0, -track.halfWidth), s2 = track.pointAtOffset(0, track.halfWidth);
        int sq = 10;
        for (int k = 0; k < sq; k++) {
            for (int row = 0; row < 2; row++) {
                double t = (k + 0.5) / sq;
                double px = s1.x + (s2.x - s1.x) * t, py = s1.y + (s2.y - s1.y) * t;
                g.setColor((k + row) % 2 == 0 ? Color.WHITE : Color.BLACK);
                g.fill(new Rectangle2D.Double(px - 4.6 + row * 9.2 - 4.6, py - 4.6, 9.2, 9.2));
            }
        }
        for (Ramp rp : ramps) rp.draw(g);
        for (Obstacle o : obstacles) o.draw(g);
        g.dispose();
    }

    private void setupRace() {
        synchronized (lock) {
            ParticleSystem ps = new ParticleSystem();
            double ang = track.tangentAngle(4);
            Point2D.Double a = track.pointAtOffset(4, -22), b = track.pointAtOffset(4, 22);
            Bike p1 = new Bike(a.x, a.y, ang, new Color(240, 90, 20), new Color(255, 255, 255), new Color(250, 200, 40), "1", ps);
            Bike p2 = new Bike(b.x, b.y, ang, new Color(30, 120, 230), new Color(230, 230, 240), new Color(40, 220, 200), vsAI ? "CPU" : "2", ps);
            List<Bike> list = new ArrayList<>();
            for (Bike k : new Bike[]{p1, p2}) {
                k.idx = track.nearestIndex(k.x, k.y);
                k.lastArcLen = track.cumulativeLength[k.idx];
                list.add(k);
            }
            particles = ps;
            bikes = list;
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
            double frame = Math.min(0.25, (now - last) / 1e9);
            last = now;
            acc += frame;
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
        for (int i = 0; i < hazeX.length; i++) {
            hazeX[i] += (14 + i * 6) * dt;
            if (hazeX[i] > W + 220) hazeX[i] = -220;
        }
        boolean anyAir = false;
        for (Bike b : bikes) anyAir |= b.airborne;
        excitement += ((anyAir ? 1 : 0.15) - excitement) * Math.min(1, dt * 3);
        if (state == State.COUNTDOWN) {
            countdownTimer -= dt;
            if (countdownTimer <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        } else if (state == State.FINISHED && Math.random() < 0.25) {
            ParticleSystem ps = particles;
            Color[] cc = {new Color(255, 80, 60), new Color(255, 220, 40), new Color(60, 160, 255), Color.WHITE, new Color(80, 220, 120)};
            ps.add(new Particle(Math.random() * W, 160, (Math.random() - 0.5) * 60, 40 + Math.random() * 80, 4, 6, 0,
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
        Bike p1 = bikes.get(0), p2 = bikes.get(1);
        InputState in1 = readKeys(KeyEvent.VK_W, KeyEvent.VK_S, KeyEvent.VK_A, KeyEvent.VK_D, KeyEvent.VK_SPACE);
        InputState in2 = ai != null ? ai.think(dt, obstacles, p1, ramps)
                : readKeys(KeyEvent.VK_UP, KeyEvent.VK_DOWN, KeyEvent.VK_LEFT, KeyEvent.VK_RIGHT, KeyEvent.VK_ENTER);
        p1.update(dt, in1, track, ramps, time);
        p2.update(dt, in2, track, ramps, time);
        collideBikes(p1, p2);
        for (Bike b : bikes) {
            for (Obstacle o : obstacles) collideObstacle(b, o);
            containInArena(b);
        }
        for (Bike b : bikes) {
            if (b.justLapped && !b.finished) {
                Point2D.Double s = track.centerline.get(0);
                particles.burst(s.x, s.y, 30, 160, new Color(255, 230, 90), Particle.Kind.CONFETTI, 5, 1.2);
            }
            if (!b.finished && b.lap >= TOTAL_LAPS) { b.finished = true; b.finishTime = raceTime; }
        }
        if (p1.finished || p2.finished) finishGrace += dt;
        if ((p1.finished && p2.finished) || finishGrace > 20) state = State.FINISHED;
    }

    private void collideBikes(Bike a, Bike b) {
        if (!a.alive || !b.alive || Math.abs(a.z - b.z) > 10 || a.ghostTimer > 0 || b.ghostTimer > 0) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = a.radius() + b.radius();
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
            a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
            double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
            if (rel < 70 || a.bumpCooldown > 0) return;
            a.bumpCooldown = 0.5; b.bumpCooldown = 0.5;
            a.damage(rel * 0.04); b.damage(rel * 0.04);
            double as = a.speed; a.speed = b.speed * 0.6; b.speed = as * 0.6;
            if (rel > 120) { a.wobbleTimer = 0.6; b.wobbleTimer = 0.6; }
            particles.burst((a.x + b.x) / 2, (a.y + b.y) / 2, 8, 140, new Color(255, 210, 90), Particle.Kind.SPARK, 3, 0.3);
        }
    }

    private void collideObstacle(Bike b, Obstacle o) {
        if (!b.alive || b.z > 8) return;
        double dx = b.x - o.x, dy = b.y - o.y, d = Math.hypot(dx, dy), min = b.radius() + o.radius;
        if (d < min && d > 1e-4) {
            b.x += dx / d * (min - d); b.y += dy / d * (min - d);
            double impact = Math.abs(b.speed);
            b.damage(impact * (o.kind == Obstacle.Kind.HAY ? 0.03 : 0.07));
            b.speed *= o.kind == Obstacle.Kind.HAY ? 0.4 : -0.3;
            if (impact > 150) b.spinOut(0.4);
            Color c = o.kind == Obstacle.Kind.HAY ? new Color(240, 210, 110) : new Color(50, 50, 50);
            particles.burst(o.x, o.y, 8, 100, c, Particle.Kind.CLOD, 3, 0.5);
        }
    }

    private void containInArena(Bike b) {
        if (!b.alive) return;
        int i = track.nearestIndex(b.x, b.y);
        double outward = -track.innerSign * track.lateralOffset(i, b.x, b.y);
        double limit = track.halfWidth + 36;
        if (!b.airborne && outward > limit) {
            Point2D.Double p = track.pointAtOffset(i, -track.innerSign * (limit - 1));
            b.x = p.x; b.y = p.y;

            double ox = -track.innerSign * track.normals.get(i).x, oy = -track.innerSign * track.normals.get(i).y;
            double vn = b.vx * ox + b.vy * oy;
            if (vn > 0) { b.vx -= 1.4 * vn * ox; b.vy -= 1.4 * vn * oy; }
            double tang = track.tangentAngle(i);
            b.angle += Util.normalizeAngle(tang - b.angle) * 0.25;
            if (vn > 90 && b.fenceCooldown <= 0) {
                b.damage(vn * 0.03);
                b.fenceCooldown = 0.6;
                particles.burst(b.x, b.y, 6, 90, new Color(240, 240, 240), Particle.Kind.SPARK, 3, 0.3);
            }
            b.speed *= 0.85;
        }
        b.x = Util.clamp(b.x, 12, W - 12);
        b.y = Util.clamp(b.y, 172, H - 12);
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(staticLayer, 0, 0, null);
        double t = time;
        drawStands(g, t);
        List<Bike> bs = bikes;
        for (Bike b : bs) b.drawShadow(g);
        particles.draw(g);

        for (Bike b : bs) if (!b.airborne) b.draw(g, t);
        for (Bike b : bs) if (b.airborne) b.draw(g, t);
        drawHaze(g);
        switch (state) {
            case MENU: drawMenu(g, t); break;
            case COUNTDOWN: drawHud(g); drawCountdown(g); break;
            case RACING: drawHud(g); break;
            case FINISHED: drawHud(g); drawFinish(g); break;
        }
    }

    private void drawStands(Graphics2D g, double t) {
        g.setPaint(new GradientPaint(0, 0, new Color(90, 170, 240), 0, 48, new Color(170, 215, 250)));
        g.fillRect(0, 0, W, 50);

        for (int layer = 0; layer < 2; layer++) {
            double sp = layer == 0 ? 8 : 20;
            g.setColor(new Color(255, 255, 255, layer == 0 ? 150 : 220));
            for (int k = 0; k < 5; k++) {
                double cx = ((k * 310 + layer * 140 + t * sp) % (W + 240)) - 120;
                double cy = 10 + layer * 14 + (k % 2) * 6;
                g.fill(new Ellipse2D.Double(cx, cy, 70, 16));
                g.fill(new Ellipse2D.Double(cx + 18, cy - 7, 40, 18));
            }
        }

        g.setPaint(new RadialGradientPaint(new Point2D.Double(1180, 12), 90, new float[]{0f, 0.25f, 1f},
                new Color[]{new Color(255, 255, 230, 255), new Color(255, 240, 170, 150), new Color(255, 240, 170, 0)}));
        g.fill(new Ellipse2D.Double(1090, -78, 180, 180));

        for (int k = 0; k < 5; k++) {
            g.setColor(k % 2 == 0 ? new Color(150, 150, 160) : new Color(128, 128, 140));
            g.fillRect(0, 50 + k * 22, W, 22);
        }
        crowd.draw(g, t, excitement);

        Random fr = new Random((long) (t * 12));
        int flashes = (int) (excitement * 6);
        for (int i = 0; i < flashes; i++) {
            int fx = fr.nextInt(W), fy = 60 + fr.nextInt(80);
            g.setColor(new Color(255, 255, 255, 220));
            g.fill(new Ellipse2D.Double(fx - 3, fy - 3, 6, 6));
            g.setColor(new Color(255, 255, 255, 60));
            g.fill(new Ellipse2D.Double(fx - 10, fy - 10, 20, 20));
        }

        for (int tx : new int[]{40, W - 60}) {
            g.setColor(new Color(70, 70, 80));
            g.fillRect(tx + 8, 0, 4, 150);
            g.setColor(new Color(50, 50, 60));
            g.fillRect(tx - 6, 2, 32, 16);
            for (int k = 0; k < 4; k++) {
                g.setColor(new Color(255, 250, 210, (int) (200 + 40 * Math.sin(t * 3 + k))));
                g.fillOval(tx - 4 + k * 7, 5, 6, 6);
            }
        }

        for (int k = 0; k < 9; k++) {
            int fx = 110 + k * 135;
            g.setColor(new Color(220, 220, 220));
            g.fillRect(fx, 26, 2, 26);
            Path2D.Double flag = new Path2D.Double();
            double w1 = Math.sin(t * 4 + k) * 3, w2 = Math.sin(t * 4 + k + 1.3) * 4;
            flag.moveTo(fx + 2, 26);
            flag.quadTo(fx + 12, 24 + w1, fx + 24, 30 + w2);
            flag.quadTo(fx + 12, 36 + w1, fx + 2, 36);
            flag.closePath();
            Color[] fc = {new Color(240, 60, 40), new Color(250, 200, 30), new Color(40, 120, 240)};
            g.setColor(fc[k % 3]);
            g.fill(flag);
        }

        g.setColor(new Color(30, 30, 36));
        g.fillRect(0, 150, W, 18);
        g.setFont(new Font("SansSerif", Font.BOLD, 13));
        String ad = "  MOTOCROSS MAYHEM  •  FULL THROTTLE  •  SEND IT  •  DIRT NATIONALS  •";
        int aw = g.getFontMetrics().stringWidth(ad);
        double off = (t * 60) % aw;
        for (double x = -off; x < W; x += aw) {
            g.setColor(new Color(255, 190, 40));
            g.drawString(ad, (int) x, 164);
        }
        g.setColor(new Color(0, 0, 0, 60));
        g.fillRect(0, 168, W, 6);
    }

    private void drawHaze(Graphics2D g) {
        for (int i = 0; i < hazeX.length; i++) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(hazeX[i], hazeY[i]), 180, new float[]{0f, 1f},
                    new Color[]{new Color(236, 200, 150, 46), new Color(236, 200, 150, 0)}));
            g.fill(new Ellipse2D.Double(hazeX[i] - 180, hazeY[i] - 180, 360, 360));
        }
    }

    private void centerText(Graphics2D g, String s, int y) {
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(0, 0, 0, 160));
        g.drawString(s, (W - g.getFontMetrics().stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        centerText(g, s, y);
    }

    private void drawMenu(Graphics2D g, double t) {
        g.setColor(new Color(20, 10, 0, 150));
        g.fillRect(0, 0, W, H);
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 68));
        shadowText(g, "MOTOCROSS MAYHEM", 230 + (int) (Math.sin(t * 2) * 4), new Color(255, 150, 30));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "Extreme Sports Racing #1  —  Sunny Dirt Stadium", 275, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 20));
        shadowText(g, "[1] Two Players        [2] Vs Computer", 360, new Color(255, 230, 120));
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W A S D + SPACE boost      P2: Arrow keys + ENTER boost", 410, Color.WHITE);
        shadowText(g, "Hit the ramps to catch air. No steering in the air — line the bike up", 450, new Color(230, 230, 230));
        shadowText(g, "with your flight path before touchdown, or eat a sketchy landing.", 474, new Color(230, 230, 230));
        shadowText(g, "Ride the outside berms in the turns for extra grip.  3 laps.  ESC quits.", 498, new Color(230, 230, 230));
    }

    private void drawCountdown(Graphics2D g) {
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 110));
        String txt = countdownTimer > 3 ? "READY" : String.valueOf((int) Math.ceil(countdownTimer));
        shadowText(g, txt, H / 2 + 30, new Color(255, 200, 40));
    }

    private void drawHud(Graphics2D g) {
        List<Bike> bs = bikes;
        if (bs.size() < 2) return;
        drawRiderHud(g, bs.get(0), 16, "P1");
        drawRiderHud(g, bs.get(1), W - 236, vsAI ? "CPU" : "P2");
        Bike lead = bs.get(0).unwrappedDistance >= bs.get(1).unwrappedDistance ? bs.get(0) : bs.get(1);
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(W / 2 - 170, 60, 340, 30, 12, 12);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        g.setColor(Color.WHITE);
        centerText(g, String.format("TIME %6.1fs   LEADER: %s", raceTime, lead.label.equals("1") ? "P1" : lead.label.equals("2") ? "P2" : "CPU"), 81);
    }

    private void drawRiderHud(Graphics2D g, Bike b, int x, String tag) {
        int y = 58;
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(x, y, 220, 70, 12, 12);
        g.setColor(b.bodyColor);
        g.fillRoundRect(x, y, 8, 70, 6, 6);
        g.setFont(new Font("Monospaced", Font.BOLD, 15));
        g.setColor(Color.WHITE);
        g.drawString(tag + "  LAP " + Math.min(b.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS + (b.finished ? "  DONE" : ""), x + 16, y + 20);
        g.setFont(new Font("Monospaced", Font.PLAIN, 11));
        g.drawString("HP", x + 16, y + 36);
        g.drawString("NOS", x + 16, y + 52);
        g.setColor(new Color(60, 60, 60));
        g.fillRect(x + 44, y + 28, 160, 9);
        g.fillRect(x + 44, y + 44, 160, 9);
        double hp = Util.clamp(b.health / 100, 0, 1);
        g.setColor(hp > 0.5 ? new Color(90, 210, 90) : hp > 0.25 ? Color.ORANGE : Color.RED);
        g.fillRect(x + 44, y + 28, (int) (160 * hp), 9);
        g.setColor(new Color(255, 170, 40));
        g.fillRect(x + 44, y + 44, (int) (160 * Util.clamp(b.boostFuel / 100, 0, 1)), 9);
        g.setFont(new Font("Monospaced", Font.BOLD, 11));
        g.setColor(b.airborne ? new Color(120, 220, 255) : new Color(200, 200, 200));
        g.drawString(b.airborne ? "AIRBORNE!" : "jumps " + b.jumps + "  perfect " + b.perfects, x + 16, y + 65);
    }

    private void drawFinish(Graphics2D g) {
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRect(0, 0, W, H);
        List<Bike> bs = bikes;
        Bike p1 = bs.get(0), p2 = bs.get(1);
        Bike win;
        if (p1.finished && p2.finished) win = p1.finishTime <= p2.finishTime ? p1 : p2;
        else win = p1.finished ? p1 : p2;
        String name = win == p1 ? "PLAYER 1" : vsAI ? "COMPUTER" : "PLAYER 2";
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 64));
        shadowText(g, "CHECKERED FLAG!", H / 2 - 80, new Color(255, 200, 40));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, "WINNER: " + name + String.format("  (%.1fs)", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        shadowText(g, String.format("P1 jumps %d / perfect %d     %s jumps %d / perfect %d",
                p1.jumps, p1.perfects, vsAI ? "CPU" : "P2", p2.jumps, p2.perfects), H / 2 + 30, new Color(230, 230, 230));
        shadowText(g, "Press R to race again or M for menu", H / 2 + 80, new Color(255, 230, 140));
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
