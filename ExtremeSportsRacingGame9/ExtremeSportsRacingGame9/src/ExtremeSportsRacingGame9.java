import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

public class ExtremeSportsRacingGame9 {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            JFrame frame = new JFrame("Downhill Skate Bombing — Extreme Sports Racing #9");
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

class Obstacle {
    enum Kind { CONE, POTHOLE }
    final Kind kind;
    double x, y, vx, vy, rot;
    final double homeX, homeY, radius;

    Obstacle(Kind kind, double x, double y, double radius) {
        this.kind = kind; this.x = x; this.y = y; this.homeX = x; this.homeY = y; this.radius = radius;
        rot = Math.random() * Math.PI;
    }

    void reset() { x = homeX; y = homeY; vx = vy = 0; }

    void update(double dt) {
        if (kind != Kind.CONE) return;
        x += vx * dt; y += vy * dt;
        rot += Math.hypot(vx, vy) * dt * 0.03;
        vx *= Math.pow(0.15, dt); vy *= Math.pow(0.15, dt);
    }

    void draw(Graphics2D g) {
        if (kind == Kind.POTHOLE) {
            g.setColor(new Color(30, 30, 34));
            g.fill(new Ellipse2D.Double(x - radius, y - radius * 0.7, radius * 2, radius * 1.4));
            g.setColor(new Color(90, 90, 96));
            g.draw(new Ellipse2D.Double(x - radius, y - radius * 0.7, radius * 2, radius * 1.4));
            return;
        }
        g.setColor(new Color(0, 0, 0, 60));
        g.fill(new Ellipse2D.Double(x - radius + 3, y - radius + 3, radius * 2, radius * 2));
        g.setColor(new Color(255, 120, 30));
        Path2D.Double base = new Path2D.Double();
        for (int i = 0; i < 4; i++) {
            double a = rot + i * Math.PI / 2;
            if (i == 0) base.moveTo(x + Math.cos(a) * radius, y + Math.sin(a) * radius);
            else base.lineTo(x + Math.cos(a) * radius, y + Math.sin(a) * radius);
        }
        base.closePath();
        g.fill(base);
        g.setColor(Color.WHITE);
        g.fill(new Ellipse2D.Double(x - radius * 0.55, y - radius * 0.55, radius * 1.1, radius * 1.1));
        g.setColor(new Color(255, 140, 40));
        g.fill(new Ellipse2D.Double(x - radius * 0.3, y - radius * 0.3, radius * 0.6, radius * 0.6));
    }
}

class Intersection {
    enum Phase { CLEAR, WARN, CROSSING }
    final double px, py, dirX, dirY, reach;
    final int trackIdx;
    Phase phase = Phase.CLEAR;
    double timer;
    double carPos;
    int carDir = 1, carType;
    double carSpeed = 260;
    Color carColor = Color.RED;
    private final Random r;

    Intersection(Track t, int idx, double reach, long seed) {
        trackIdx = idx;
        Point2D.Double p = t.centerline.get(idx), n = t.normals.get(idx);
        px = p.x; py = p.y; dirX = n.x; dirY = n.y; this.reach = reach;
        r = new Random(seed);
        timer = 2 + r.nextDouble() * 5;
    }

    void update(double dt) {
        timer -= dt;
        switch (phase) {
            case CLEAR:
                if (timer <= 0) { phase = Phase.WARN; timer = 1.7; }
                break;
            case WARN:
                if (timer <= 0) {
                    phase = Phase.CROSSING;
                    carDir = r.nextBoolean() ? 1 : -1;
                    carPos = -reach * carDir;
                    carSpeed = 230 + r.nextDouble() * 90;
                    carType = r.nextInt(3);
                    Color[] pal = { new Color(200, 40, 50), new Color(40, 90, 170), new Color(240, 240, 235), new Color(30, 140, 110), new Color(90, 60, 130) };
                    carColor = carType == 1 ? new Color(250, 200, 30) : pal[r.nextInt(pal.length)];
                }
                break;
            case CROSSING:
                carPos += carDir * carSpeed * dt;
                if (carPos * carDir > reach) { phase = Phase.CLEAR; timer = 3.2 + r.nextDouble() * 4.5; }
                break;
        }
    }

    double carX() { return px + dirX * carPos; }
    double carY() { return py + dirY * carPos; }
    double carHalfLen() { return carType == 2 ? 32 : 26; }

    double distanceToCar(double x, double y) {
        if (phase != Phase.CROSSING) return Double.MAX_VALUE;
        double hl = carHalfLen() * 0.75;
        double ax = carX() - dirX * hl, ay = carY() - dirY * hl;
        double bx = carX() + dirX * hl, by = carY() + dirY * hl;
        return Line2D.ptSegDist(ax, ay, bx, by, x, y);
    }

    boolean dangerous() { return phase == Phase.CROSSING || (phase == Phase.WARN && timer < 0.9); }

    void drawOverlay(Graphics2D g, Track t, double time) {
        Point2D.Double tg = t.tangent(trackIdx);
        double hw = 17, len = t.halfWidth + 4;
        Path2D.Double strip = new Path2D.Double();
        strip.moveTo(px - tg.x * hw - dirX * len, py - tg.y * hw - dirY * len);
        strip.lineTo(px + tg.x * hw - dirX * len, py + tg.y * hw - dirY * len);
        strip.lineTo(px + tg.x * hw + dirX * len, py + tg.y * hw + dirY * len);
        strip.lineTo(px - tg.x * hw + dirX * len, py - tg.y * hw + dirY * len);
        strip.closePath();
        if (phase == Phase.WARN && ((int) (time * 6)) % 2 == 0) {
            g.setColor(new Color(255, 190, 30, 90));
            g.fill(strip);
        } else if (phase == Phase.CROSSING) {
            g.setColor(new Color(230, 40, 40, 70));
            g.fill(strip);
        }

        for (int side = -1; side <= 1; side += 2) {
            Point2D.Double s = t.pointAtOffset(trackIdx - 7, side * (t.halfWidth + 16));
            g.setColor(new Color(40, 40, 44));
            g.fill(new RoundRectangle2D.Double(s.x - 6, s.y - 15, 12, 30, 5, 5));
            Color[] lamp = { new Color(70, 20, 20), new Color(70, 55, 15), new Color(15, 60, 25) };
            if (phase == Phase.CROSSING) lamp[0] = new Color(255, 60, 50);
            else if (phase == Phase.WARN) { if (((int) (time * 6)) % 2 == 0) lamp[1] = new Color(255, 200, 40); }
            else lamp[2] = new Color(70, 240, 110);
            for (int i = 0; i < 3; i++) {
                g.setColor(lamp[i]);
                g.fill(new Ellipse2D.Double(s.x - 4, s.y - 12 + i * 8.5, 8, 8));
                if (lamp[i].getRed() > 200 || lamp[i].getGreen() > 200) {
                    g.setColor(Util.alpha(lamp[i], 70));
                    g.fill(new Ellipse2D.Double(s.x - 10, s.y - 18 + i * 8.5, 20, 20));
                }
            }
        }
    }

    void drawCar(Graphics2D g) {
        if (phase != Phase.CROSSING) return;
        AffineTransform old = g.getTransform();
        g.translate(carX(), carY());
        g.rotate(Math.atan2(dirY * carDir, dirX * carDir));
        double hl = carHalfLen(), hwid = carType == 2 ? 14 : 12;
        g.setColor(new Color(0, 0, 0, 70));
        g.fill(new RoundRectangle2D.Double(-hl + 4, -hwid + 5, hl * 2, hwid * 2, 12, 12));
        g.setColor(carColor);
        g.fill(new RoundRectangle2D.Double(-hl, -hwid, hl * 2, hwid * 2, 12, 12));
        g.setColor(carColor.darker());
        g.draw(new RoundRectangle2D.Double(-hl, -hwid, hl * 2, hwid * 2, 12, 12));
        g.setColor(new Color(60, 90, 120));
        g.fill(new RoundRectangle2D.Double(hl * 0.25, -hwid + 3, hl * 0.35, hwid * 2 - 6, 6, 6));
        g.fill(new RoundRectangle2D.Double(-hl * 0.75, -hwid + 3, hl * 0.25, hwid * 2 - 6, 6, 6));
        g.setColor(Util.mix(carColor, Color.WHITE, 0.25));
        g.fill(new RoundRectangle2D.Double(-hl * 0.45, -hwid + 3, hl * 0.68, hwid * 2 - 6, 5, 5));
        if (carType == 1) {
            g.setColor(new Color(30, 30, 30));
            g.fill(new Rectangle2D.Double(-6, -4, 12, 8));
            g.setColor(Color.WHITE);
            g.setFont(new Font("SansSerif", Font.BOLD, 6));
            g.drawString("TAXI", -6, 2);
        }
        g.setColor(new Color(255, 250, 200));
        g.fill(new Ellipse2D.Double(hl - 5, -hwid + 2, 5, 5));
        g.fill(new Ellipse2D.Double(hl - 5, hwid - 7, 5, 5));
        g.setColor(new Color(255, 250, 200, 50));
        g.fill(new Arc2D.Double(hl - 10, -40, 90, 80, -25, 50, Arc2D.PIE));
        g.setColor(new Color(220, 30, 30));
        g.fill(new Rectangle2D.Double(-hl, -hwid + 2, 3, 5));
        g.fill(new Rectangle2D.Double(-hl, hwid - 7, 3, 5));
        g.setTransform(old);
    }
}

class Skater {
    double x, y, angle, vx, vy, speed;
    double health = 100, boostFuel = 100;
    boolean boosting, alive = true, finished, justLapped;
    double respawnTimer, downTimer, invuln, wobbleTimer, finishTime = -1;
    int lap;
    double lastArcLen, unwrappedDistance;
    double animT, lastThrottle, offRoadTime;
    final Color shirt, deck, helmet, wheels;
    final String label;
    final ParticleSystem particles;

    static final double MAX_SPEED = 390, MAX_REVERSE = -50, ACCEL = 240, BRAKE = 470, FRICTION = 60;
    static final double TURN_RATE = 2.9, GRIP = 6.4, BOOST_MULT = 1.42, RADIUS = 14, SLOPE = 55;
    private double trailTimer;

    Skater(double x, double y, double angle, Color shirt, Color deck, Color helmet, Color wheels, String label, ParticleSystem ps) {
        this.x = x; this.y = y; this.angle = angle;
        this.shirt = shirt; this.deck = deck; this.helmet = helmet; this.wheels = wheels;
        this.label = label; this.particles = ps;
    }

    double radius() { return RADIUS; }

    void update(double dt, InputState in, Track track) {
        justLapped = false;
        animT += dt;
        if (invuln > 0) invuln -= dt;
        if (!alive) {
            respawnTimer -= dt;
            if (respawnTimer <= 0) respawn(track);
            return;
        }
        boolean onTrack = track.distanceFromCenterline(x, y) < track.halfWidth;
        if (!onTrack && !finished) offRoadTime += dt;
        if (downTimer > 0) {
            downTimer -= dt;
            speed *= Math.pow(0.05, dt);
            boosting = false;
        } else {
            if (wobbleTimer > 0) { wobbleTimer -= dt; angle += Math.sin(animT * 28) * 0.035; }
            applyControls(dt, in, onTrack);
            speed += SLOPE * Math.sin(angle) * dt;
            speed = Math.min(speed, MAX_SPEED * BOOST_MULT * 1.1);
            if (finished) speed *= Math.pow(0.2, dt);
        }
        double dvx = Math.cos(angle) * speed, dvy = Math.sin(angle) * speed;
        double grip = downTimer > 0 ? 3.0 : Math.max(2.2, GRIP - Util.clamp(Math.abs(speed) / MAX_SPEED, 0, 1) * 2.6);
        double blend = Util.clamp(grip * dt, 0, 1);
        vx += (dvx - vx) * blend;
        vy += (dvy - vy) * blend;
        x = Util.clamp(x + vx * dt, 8, 1272);
        y = Util.clamp(y + vy * dt, 8, 712);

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

        if (boosting) boostFuel = Math.max(0, boostFuel - 40 * dt);
        else boostFuel = Math.min(100, boostFuel + 13 * dt);
        emitTrail(dt, onTrack);
    }

    private void applyControls(double dt, InputState in, boolean onTrack) {
        lastThrottle = in.throttle;
        boosting = in.boost && boostFuel > 5 && in.throttle > 0;
        double top = MAX_SPEED * (boosting ? BOOST_MULT : 1.0) * (onTrack ? 1.0 : 0.5);
        if (in.throttle > 0.05) speed += ACCEL * (boosting ? 1.5 : 1.0) * dt;
        else if (in.throttle < -0.05) speed -= (speed > 10 ? BRAKE : ACCEL * 0.3) * dt;
        else speed -= Math.signum(speed) * Math.min(Math.abs(speed), FRICTION * dt);
        if (!onTrack && speed > top) speed -= 420 * dt;
        speed = Util.clamp(speed, MAX_REVERSE, Math.max(top, Math.min(speed, top * 1.15)));
        double sf = Util.clamp(Math.abs(speed) / 170, 0.3, 1.0);
        angle += in.steer * TURN_RATE * dt * sf * (speed < 0 ? -1 : 1);
    }

    private void emitTrail(double dt, boolean onTrack) {
        trailTimer -= dt;
        double spd = Math.hypot(vx, vy);
        if (trailTimer > 0 || spd < 40) return;
        trailTimer = 0.05;
        double rx = x - Math.cos(angle) * 20, ry = y - Math.sin(angle) * 20;
        if (boosting) {
            for (int i = -1; i <= 1; i += 2) {
                double ox = -Math.sin(angle) * 10 * i, oy = Math.cos(angle) * 10 * i;
                particles.add(new Particle(x + ox, y + oy, vx * 0.6, vy * 0.6, 0.25, 4, 0,
                        new Color(255, 255, 255, 170), Particle.Kind.STREAK));
            }
        }
        if (lastThrottle < -0.05 && spd > 80) {
            particles.add(new Particle(rx, ry, (Math.random() - 0.5) * 50, (Math.random() - 0.5) * 50, 0.35,
                    3, 2, new Color(255, 180, 80), Particle.Kind.SPARK));
        }
        if (!onTrack) {
            particles.add(new Particle(rx, ry, -vx * 0.1, -vy * 0.1, 0.5, 6, 10, new Color(200, 190, 170, 140), Particle.Kind.DUST));
        }
    }

    boolean knockDown(double pushX, double pushY, double dmg) {
        if (!alive || invuln > 0) return false;
        downTimer = 1.3;
        invuln = 2.6;
        vx = pushX; vy = pushY;
        speed *= 0.15;
        for (int i = 0; i < 14; i++) {
            double a = Math.random() * Math.PI * 2, sp = 60 + Math.random() * 120;
            particles.add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.6, 5, -3,
                    i % 2 == 0 ? new Color(255, 230, 90) : Color.WHITE, Particle.Kind.STAR));
        }
        damage(dmg);
        return true;
    }

    void wobble(double t) { if (downTimer <= 0) wobbleTimer = Math.max(wobbleTimer, t); }

    void damage(double amount) {
        if (!alive) return;
        health -= amount;
        if (health <= 0) {
            health = 0;
            alive = false;
            respawnTimer = 2.0;
            for (int i = 0; i < 24; i++) {
                double a = Math.random() * Math.PI * 2, sp = 50 + Math.random() * 150;
                particles.add(new Particle(x, y, Math.cos(a) * sp, Math.sin(a) * sp, 0.7, 5, 6,
                        new Color(230, 225, 215, 180), Particle.Kind.DUST));
            }
        }
    }

    private void respawn(Track track) {
        alive = true;
        health = 65;
        speed = vx = vy = 0;
        downTimer = 0;
        invuln = 1.5;
        int idx = track.nearestIndex(x, y);
        Point2D.Double p = track.centerline.get(idx);
        x = p.x; y = p.y;
        angle = track.angleAt(idx);
    }

    void draw(Graphics2D g) {
        if (!alive) return;
        AffineTransform old = g.getTransform();
        Composite oc = g.getComposite();
        if (invuln > 0 && downTimer <= 0 && ((int) (animT * 12)) % 2 == 0)
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.5f));
        g.translate(x, y);
        g.rotate(angle);
        g.setColor(new Color(0, 0, 0, 55));
        g.fill(new RoundRectangle2D.Double(-20, -3, 46, 17, 12, 12));
        if (downTimer > 0) drawFallen(g);
        else { drawBoard(g); drawRider(g); }
        g.setTransform(old);
        g.setComposite(oc);
        g.setFont(new Font("SansSerif", Font.BOLD, 11));
        g.setColor(new Color(0, 0, 0, 120));
        g.drawString(label, (int) x - 5, (int) y - 21);
        g.setColor(Color.WHITE);
        g.drawString(label, (int) x - 6, (int) y - 22);
    }

    private void drawBoard(Graphics2D g) {
        g.setColor(wheels);
        g.fill(new RoundRectangle2D.Double(-19, -10, 7, 4, 2, 2));
        g.fill(new RoundRectangle2D.Double(-19, 6, 7, 4, 2, 2));
        g.fill(new RoundRectangle2D.Double(12, -10, 7, 4, 2, 2));
        g.fill(new RoundRectangle2D.Double(12, 6, 7, 4, 2, 2));
        g.setColor(new Color(150, 150, 160));
        g.fill(new Rectangle2D.Double(-17, -7, 3, 14));
        g.fill(new Rectangle2D.Double(14, -7, 3, 14));
        g.setColor(deck);
        g.fill(new RoundRectangle2D.Double(-24, -6.5, 48, 13, 13, 13));
        g.setColor(new Color(34, 34, 38));
        g.fill(new RoundRectangle2D.Double(-20, -4.8, 40, 9.6, 9, 9));
        g.setColor(Util.alpha(deck, 200));
        Path2D.Double chev = new Path2D.Double();
        chev.moveTo(16, -3); chev.lineTo(21, 0); chev.lineTo(16, 3);
        g.setStroke(new BasicStroke(1.5f));
        g.draw(chev);
        g.setStroke(new BasicStroke(1f));
    }

    private void drawRider(Graphics2D g) {
        boolean tuck = boosting;
        double sway = Math.sin(animT * 3.3) * 0.12;
        boolean pushing = lastThrottle > 0.05 && speed < 170 && !tuck;
        g.setColor(new Color(240, 240, 240));
        g.fill(new Ellipse2D.Double(5, -3.5, 10, 7));
        if (pushing) {
            double ph = Math.sin(animT * 9);
            g.fill(new Ellipse2D.Double(-12 + ph * 8, 9, 10, 6));
        } else {
            g.fill(new Ellipse2D.Double(-14, -3, 10, 7));
        }
        AffineTransform o = g.getTransform();
        g.rotate(sway);

        g.setColor(shirt);
        double tw = tuck ? 20 : 25, th = tuck ? 13 : 11;
        g.fill(new Ellipse2D.Double(-tw / 2, -th / 2 + 1, tw, th));
        g.setColor(shirt.darker());
        g.draw(new Ellipse2D.Double(-tw / 2, -th / 2 + 1, tw, th));
        g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(new Color(225, 180, 140));
        if (tuck) {
            g.draw(new Line2D.Double(-8, 3, -15, 6));
            g.draw(new Line2D.Double(8, 3, 2, 8));
        } else {
            double armSwing = Math.sin(animT * 2.4) * 4;
            g.draw(new Line2D.Double(10, 0, 20, -6 + armSwing));
            g.draw(new Line2D.Double(-10, 1, -20, 5 - armSwing));
            g.setColor(new Color(60, 60, 60));
            g.fill(new Ellipse2D.Double(18, -9 + armSwing, 5, 5));
            g.fill(new Ellipse2D.Double(-23, 2 - armSwing, 5, 5));
        }
        g.setStroke(new BasicStroke(1f));
        g.setColor(helmet);
        g.fill(new Ellipse2D.Double(-5, -6, 13, 13));
        g.setColor(helmet.darker());
        g.fill(new Arc2D.Double(-5, -6, 13, 13, 40, 100, Arc2D.CHORD));
        g.setColor(new Color(255, 255, 255, 150));
        g.fill(new Ellipse2D.Double(-1, -3, 4, 3));
        g.setTransform(o);
    }

    private void drawFallen(Graphics2D g) {
        AffineTransform o = g.getTransform();
        g.translate(14, 14);
        g.rotate(1.1 + animT * 2.5);
        drawBoard(g);
        g.setTransform(o);
        g.setColor(shirt);
        g.fill(new Ellipse2D.Double(-14, -7, 24, 14));
        g.setColor(new Color(50, 60, 90));
        g.fill(new RoundRectangle2D.Double(-26, -5, 14, 5, 4, 4));
        g.fill(new RoundRectangle2D.Double(-26, 1, 14, 5, 4, 4));
        g.setColor(helmet);
        g.fill(new Ellipse2D.Double(8, -6, 12, 12));
        for (int i = 0; i < 3; i++) {
            double a = animT * 6 + i * 2.1;
            g.setColor(new Color(255, 230, 80));
            g.fill(new Ellipse2D.Double(14 + Math.cos(a) * 11 - 2, Math.sin(a) * 11 - 2, 4, 4));
        }
    }
}

class AIDriver {
    private final Skater s;
    private final Track track;
    private double boostCooldown, stuckTimer, reverseTimer, lastProgress;

    AIDriver(Skater s, Track track) { this.s = s; this.track = track; }

    InputState think(double dt, List<Obstacle> obstacles, List<Intersection> crossings) {
        InputState in = new InputState();
        int idx = track.nearestIndex(s.x, s.y);
        Point2D.Double target = track.centerline.get((idx + 14) % track.size());
        double diff = Util.normalizeAngle(Math.atan2(target.y - s.y, target.x - s.x) - s.angle);
        for (Obstacle o : obstacles) {
            if (o.kind != Obstacle.Kind.CONE) continue;
            double dx = o.x - s.x, dy = o.y - s.y, d = Math.hypot(dx, dy);
            if (d < 80) {
                double a = Util.normalizeAngle(Math.atan2(dy, dx) - s.angle);
                if (Math.abs(a) < 0.7) diff += a < 0 ? 0.45 : -0.45;
            }
        }
        in.steer = Util.clamp(diff * 1.7, -1, 1);
        Point2D.Double far = track.centerline.get((idx + 45) % track.size());
        double farDiff = Math.abs(Util.normalizeAngle(Math.atan2(far.y - s.y, far.x - s.x) - s.angle));
        double wanted = Skater.MAX_SPEED * (1 - 0.62 * Util.clamp(farDiff / 0.8, 0, 1));
        in.throttle = Math.abs(diff) > 1.2 ? 0.2 : (s.speed > wanted + 25 ? -0.7 : 1.0);
        for (Intersection c : crossings) {
            double dx = c.px - s.x, dy = c.py - s.y, d = Math.hypot(dx, dy);
            double ahead = dx * Math.cos(s.angle) + dy * Math.sin(s.angle);
            if (d < 175 && ahead > 10 && c.dangerous()) in.throttle = s.speed > 70 ? -1 : 0;
        }
        boostCooldown -= dt;
        if (Math.abs(diff) < 0.2 && in.throttle > 0.9 && boostCooldown <= 0 && Math.random() < 0.02) {
            boostCooldown = 2.5;
        }
        in.boost = boostCooldown > 1.4 && in.throttle > 0.9;
        stuckTimer += dt;
        if (s.unwrappedDistance > lastProgress + 40 || !s.alive || s.downTimer > 0) { lastProgress = s.unwrappedDistance; stuckTimer = 0; }
        boolean waiting = false;
        for (Intersection c : crossings) if (c.dangerous() && Math.hypot(c.px - s.x, c.py - s.y) < 175) waiting = true;
        if (waiting) stuckTimer = 0;
        if (reverseTimer > 0) {
            reverseTimer -= dt;
            in.throttle = -1;
            in.steer = -in.steer;
            in.boost = false;
        } else if (stuckTimer > 2.5) {
            reverseTimer = 0.9;
            stuckTimer = 0;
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
    volatile List<Skater> riders = new ArrayList<>();
    final List<Obstacle> obstacles = new ArrayList<>();
    final List<Intersection> crossings = new ArrayList<>();
    final ParticleSystem particles = new ParticleSystem();
    private AIDriver ai;
    private double countdown, raceTime, time, finishGrace = -1;
    private BufferedImage staticLayer;
    private Thread thread;

    private double cableCarX = 300, cableCarDir = 1, cableCarPause, bellRing;
    private final double[] boatX = { 120, 520, 860 }, boatSpd = { 18, -12, 9 };
    private final double[][] gulls = new double[5][3];
    private final double[][] fog = new double[7][3];

    GamePanel() {
        setPreferredSize(new Dimension(W, H));
        setFocusable(true);
        addKeyListener(this);
        setupWorld();
    }

    private void setupWorld() {
        List<Point2D.Double> raw = new ArrayList<>();
        double cx = W / 2.0, cy = 382, a = 498, b = 243, n = 8.0;
        for (int i = 0; i < 1600; i++) {
            double t = -2 * Math.PI * i / 1600;
            double ct = Math.cos(t), st = Math.sin(t);
            raw.add(new Point2D.Double(cx + Math.signum(ct) * Math.pow(Math.abs(ct), 2 / n) * a,
                    cy - Math.signum(st) * Math.pow(Math.abs(st), 2 / n) * b));
        }

        int startI = 0;
        double best = 1e9;
        for (int i = 0; i < raw.size(); i++) {
            double d = raw.get(i).distance(cx - 120, cy - b);
            if (d < best) { best = d; startI = i; }
        }
        List<Point2D.Double> rot = new ArrayList<>();
        for (int i = 0; i < raw.size(); i++) rot.add(raw.get((startI + i) % raw.size()));
        track = new Track(rot, 96, 640);

        double[][] xs = { { 380, cy - b }, { 900, cy - b }, { cx + a, cy }, { 640, cy + b } };
        long seed = 11;
        for (double[] p : xs) crossings.add(new Intersection(track, track.nearestIndex(p[0], p[1]), track.halfWidth + 120, seed++));

        Random r = new Random(9);
        int[] coneIdx = { 60, 150, 250, 330, 420, 520, 590 };
        for (int ci : coneIdx) {
            Point2D.Double p = track.pointAtOffset(ci, (r.nextBoolean() ? 1 : -1) * (18 + r.nextDouble() * 22));
            obstacles.add(new Obstacle(Obstacle.Kind.CONE, p.x, p.y, 8));
        }
        int[] holeIdx = { 110, 290, 470 };
        for (int hi : holeIdx) {
            Point2D.Double p = track.pointAtOffset(hi, (r.nextDouble() - 0.5) * 50);
            obstacles.add(new Obstacle(Obstacle.Kind.POTHOLE, p.x, p.y, 11));
        }
        Random gr = new Random(5);
        for (double[] gl : gulls) { gl[0] = gr.nextDouble() * W; gl[1] = 40 + gr.nextDouble() * 640; gl[2] = gr.nextDouble() * 6; }
        for (double[] f : fog) { f[0] = gr.nextDouble() * W; f[1] = gr.nextDouble() * 90; f[2] = 60 + gr.nextDouble() * 80; }
        buildStaticLayer();
    }

    private void setupRace() {
        particles.clear();
        for (Obstacle o : obstacles) o.reset();
        int si = 3;
        double ang = track.angleAt(si);
        Point2D.Double p1 = track.pointAtOffset(si, -22), p2 = track.pointAtOffset(si, 22);
        Skater a = new Skater(p1.x, p1.y, ang, new Color(230, 80, 60), new Color(240, 170, 60), new Color(250, 250, 250), new Color(255, 140, 40), "P1", particles);
        Skater b = new Skater(p2.x, p2.y, ang, new Color(60, 150, 220), new Color(90, 200, 160), new Color(30, 30, 40), new Color(120, 230, 120), vsAI ? "CPU" : "P2", particles);
        for (Skater s : new Skater[] { a, b }) {
            s.lastArcLen = track.progress(s.x, s.y);
            s.unwrappedDistance = s.lastArcLen;
        }
        List<Skater> list = new ArrayList<>();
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
            double ft = Math.min(0.25, (now - last) / 1e9);
            last = now;
            acc += ft;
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
        updateAmbient(dt);
        for (Intersection c : crossings) c.update(dt);
        for (Obstacle o : obstacles) o.update(dt);
        if (state == State.COUNTDOWN) {
            countdown -= dt;
            if (countdown <= 0) state = State.RACING;
        } else if (state == State.RACING) {
            updateRace(dt);
        }
        particles.update(dt);
    }

    private void updateAmbient(double dt) {
        if (cableCarPause > 0) cableCarPause -= dt;
        else {
            cableCarX += cableCarDir * 55 * dt;
            if (cableCarX > 1000 || cableCarX < 285) { cableCarDir = -cableCarDir; cableCarPause = 1.8; bellRing = 1.0; }
        }
        if (bellRing > 0) bellRing -= dt;
        for (int i = 0; i < boatX.length; i++) {
            boatX[i] += boatSpd[i] * dt;
            if (boatX[i] > W + 40) boatX[i] = -40;
            if (boatX[i] < -40) boatX[i] = W + 40;
        }
        for (double[] gl : gulls) {
            gl[0] += 70 * dt; gl[1] += Math.sin(time * 0.7 + gl[2]) * 12 * dt; gl[2] += dt * 0.1;
            if (gl[0] > W + 60) { gl[0] = -60; gl[1] = 40 + Math.random() * 640; }
        }
        for (double[] f : fog) {
            f[0] += 14 * dt;
            if (f[0] - f[2] > W) f[0] = -f[2];
        }
    }

    private void updateRace(double dt) {
        raceTime += dt;
        List<Skater> rs = riders;
        Skater p1 = rs.get(0), p2 = rs.get(1);
        InputState in1 = new InputState();
        in1.throttle = keys.contains(KeyEvent.VK_W) ? 1 : keys.contains(KeyEvent.VK_S) ? -1 : 0;
        in1.steer = keys.contains(KeyEvent.VK_A) ? -1 : keys.contains(KeyEvent.VK_D) ? 1 : 0;
        in1.boost = keys.contains(KeyEvent.VK_SPACE);
        InputState in2;
        if (vsAI) in2 = ai.think(dt, obstacles, crossings);
        else {
            in2 = new InputState();
            in2.throttle = keys.contains(KeyEvent.VK_UP) ? 1 : keys.contains(KeyEvent.VK_DOWN) ? -1 : 0;
            in2.steer = keys.contains(KeyEvent.VK_LEFT) ? -1 : keys.contains(KeyEvent.VK_RIGHT) ? 1 : 0;
            in2.boost = keys.contains(KeyEvent.VK_ENTER);
        }
        if (p1.finished) in1 = new InputState();
        if (p2.finished) in2 = new InputState();
        p1.update(dt, in1, track);
        p2.update(dt, in2, track);

        resolveRiders(p1, p2);
        for (Skater s : rs) {
            if (!s.alive) continue;
            for (Obstacle o : obstacles) hitObstacle(s, o);
            for (Intersection c : crossings) {
                if (c.distanceToCar(s.x, s.y) < 12 + s.radius()) {
                    double px = c.dirX * c.carDir * 150, py = c.dirY * c.carDir * 150;
                    if (s.knockDown(px, py, 28)) {
                        for (int i = 0; i < 10; i++) {
                            double a = Math.random() * Math.PI * 2;
                            particles.add(new Particle(s.x, s.y, Math.cos(a) * 150, Math.sin(a) * 150, 0.3, 3, 0,
                                    new Color(255, 220, 120), Particle.Kind.SPARK));
                        }
                    }
                }
            }
            if (s.justLapped && !s.finished) {
                Point2D.Double sp = track.centerline.get(0);
                particles.confetti(sp.x, sp.y);
            }
            if (!s.finished && s.lap >= TOTAL_LAPS) { s.finished = true; s.finishTime = raceTime; }
        }
        if (p1.finished && p2.finished) state = State.FINISHED;
        else if ((p1.finished || p2.finished) && finishGrace < 0) finishGrace = 15;
        if (finishGrace > 0) {
            finishGrace -= dt;
            if (finishGrace <= 0) state = State.FINISHED;
        }
    }

    private void hitObstacle(Skater s, Obstacle o) {
        double dx = s.x - o.x, dy = s.y - o.y, d = Math.hypot(dx, dy);
        if (o.kind == Obstacle.Kind.POTHOLE) {
            if (d < o.radius + 4 && Math.abs(s.speed) > 120 && s.wobbleTimer <= 0) { s.wobble(0.7); s.damage(3); s.speed *= 0.8; }
            return;
        }
        double min = s.radius() + o.radius;
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d;
            s.x += nx * (min - d); s.y += ny * (min - d);
            o.vx = -nx * Math.abs(s.speed) * 0.9 + s.vx * 0.4;
            o.vy = -ny * Math.abs(s.speed) * 0.9 + s.vy * 0.4;
            s.speed *= 0.75;
            s.wobble(0.5);
            s.damage(4);
        }
    }

    private void resolveRiders(Skater a, Skater b) {
        if (!a.alive || !b.alive) return;
        double dx = b.x - a.x, dy = b.y - a.y, d = Math.hypot(dx, dy), min = a.radius() + b.radius();
        if (d < min && d > 1e-4) {
            double nx = dx / d, ny = dy / d, ov = (min - d) / 2;
            a.x -= nx * ov; a.y -= ny * ov; b.x += nx * ov; b.y += ny * ov;
            double rel = Math.hypot(a.vx - b.vx, a.vy - b.vy);
            a.vx -= nx * rel * 0.3; a.vy -= ny * rel * 0.3;
            b.vx += nx * rel * 0.3; b.vy += ny * rel * 0.3;
            if (rel > 140) { a.wobble(0.4); b.wobble(0.4); a.damage(rel * 0.02); b.damage(rel * 0.02); }
        }
    }

    String debugStatus() {
        StringBuilder sb = new StringBuilder("state=" + state);
        for (Skater s : riders) sb.append(String.format(" [%s lap=%d dist=%.0f hp=%.0f x=%.0f y=%.0f off=%.1fs]", s.label, s.lap, s.unwrappedDistance, s.health, s.x, s.y, s.offRoadTime));
        return sb.toString();
    }

    private void buildStaticLayer() {
        staticLayer = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = staticLayer.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        g.setColor(new Color(128, 126, 124));
        g.fillRect(0, 0, W, H);
        int[] colX = { 0, 380, 640, 900, W };
        int[] rowY = { 70, 230, 380, 530, H + 40 };
        Random r = new Random(1906);
        Color[] roofs = { new Color(236, 176, 160), new Color(245, 214, 150), new Color(170, 205, 220), new Color(200, 180, 220),
                new Color(240, 236, 220), new Color(160, 200, 170), new Color(230, 150, 120), new Color(250, 222, 196) };
        for (int ci = 0; ci < colX.length - 1; ci++) {
            for (int ri = 0; ri < rowY.length - 1; ri++) {
                double bx = colX[ci] + 17, by = rowY[ri] + 17, bw = colX[ci + 1] - colX[ci] - 34, bh = rowY[ri + 1] - rowY[ri] - 34;
                if (ci == 0) { bx -= 17; bw += 17; }
                if (ci == colX.length - 2) bw += 17;
                g.setColor(new Color(214, 206, 192));
                g.fill(new RoundRectangle2D.Double(bx, by, bw, bh, 10, 10));
                boolean park = (ci == 1 && ri == 1) || (ci == 2 && ri == 2);
                if (park) {
                    g.setColor(new Color(118, 176, 92));
                    g.fill(new RoundRectangle2D.Double(bx + 6, by + 6, bw - 12, bh - 12, 18, 18));
                    g.setColor(new Color(210, 196, 160));
                    g.setStroke(new BasicStroke(3));
                    g.draw(new QuadCurve2D.Double(bx + 10, by + bh - 10, bx + bw / 2, by, bx + bw - 10, by + bh - 14));
                    g.setStroke(new BasicStroke(1));
                    for (int k = 0; k < 9; k++) drawTree(g, bx + 18 + r.nextDouble() * (bw - 36), by + 16 + r.nextDouble() * (bh - 32), 9 + r.nextDouble() * 7);
                    continue;
                }

                for (int side = 0; side < 2; side++) {
                    double lx = bx + 5;
                    while (lx < bx + bw - 20) {
                        double lw = 22 + r.nextInt(16);
                        lw = Math.min(lw, bx + bw - 5 - lx);
                        double lh = Math.min(bh / 2 - 7, 40 + r.nextInt(16));
                        double ly = side == 0 ? by + 5 : by + bh - 5 - lh;
                        Color rc = roofs[r.nextInt(roofs.length)];
                        g.setColor(new Color(0, 0, 0, 45));
                        g.fill(new Rectangle2D.Double(lx + 3, ly + 3, lw - 2, lh));
                        g.setColor(rc);
                        g.fill(new Rectangle2D.Double(lx, ly, lw - 2, lh));
                        g.setColor(rc.darker());
                        g.draw(new Line2D.Double(lx + (lw - 2) / 2, ly + 2, lx + (lw - 2) / 2, ly + lh - 2));
                        g.setColor(Util.alpha(Color.WHITE, 70));
                        g.fill(new Rectangle2D.Double(lx, ly, (lw - 2) / 2, lh));
                        if (r.nextDouble() < 0.25) drawTree(g, lx + lw / 2, side == 0 ? ly + lh + 8 : ly - 8, 7);
                        lx += lw;
                    }
                }
            }
        }

        double[][] hills = { { 300, 300, 380, 50 }, { 980, 520, 420, 45 }, { 640, 640, 300, -40 }, { 120, 650, 260, -35 }, { 1150, 160, 260, 35 } };
        for (double[] h : hills) {
            Color c = h[3] > 0 ? new Color(255, 245, 220, (int) h[3]) : new Color(40, 30, 60, (int) -h[3]);
            g.setPaint(new RadialGradientPaint(new Point2D.Double(h[0], h[1]), (float) h[2], new float[] { 0f, 1f }, new Color[] { c, Util.alpha(c, 0) }));
            g.fill(new Ellipse2D.Double(h[0] - h[2], h[1] - h[2], h[2] * 2, h[2] * 2));
        }

        g.setColor(new Color(90, 86, 82));
        g.setStroke(new BasicStroke(2));
        g.draw(new Line2D.Double(250, 375, 1035, 375));
        g.draw(new Line2D.Double(250, 389, 1035, 389));
        g.setColor(new Color(60, 58, 56));
        g.draw(new Line2D.Double(250, 382, 1035, 382));
        g.setStroke(new BasicStroke(1));
        for (int tx = 260; tx < 1030; tx += 14) { g.setColor(new Color(105, 100, 96)); g.drawLine(tx, 372, tx, 392); }
        for (double tx : new double[] { 252, 1033 }) {
            g.setColor(new Color(110, 100, 90));
            g.fill(new Ellipse2D.Double(tx - 22, 360, 44, 44));
            g.setColor(new Color(80, 74, 66));
            g.draw(new Ellipse2D.Double(tx - 22, 360, 44, 44));
        }

        g.setColor(new Color(222, 216, 204));
        g.fill(track.band(track.halfWidth + 9));
        g.setColor(new Color(64, 66, 72));
        g.fill(track.band(track.halfWidth));
        g.setStroke(new BasicStroke(2f));
        g.setColor(new Color(240, 240, 235));
        g.draw(track.pathAtOffset(track.halfWidth - 5));
        g.draw(track.pathAtOffset(-track.halfWidth + 5));
        g.setColor(new Color(246, 196, 50));
        g.setStroke(new BasicStroke(1.6f));
        g.draw(track.pathAtOffset(2.2));
        g.draw(track.pathAtOffset(-2.2));
        g.setStroke(new BasicStroke(1));
        for (int i = 0; i < track.size(); i += 53) {
            Point2D.Double p = track.pointAtOffset(i + 20, 26);
            g.setColor(new Color(80, 82, 88));
            g.fill(new Ellipse2D.Double(p.x - 7, p.y - 7, 14, 14));
            g.setColor(new Color(50, 52, 56));
            g.draw(new Ellipse2D.Double(p.x - 7, p.y - 7, 14, 14));
            g.drawLine((int) p.x - 5, (int) p.y, (int) p.x + 5, (int) p.y);
        }

        for (Intersection c : crossings) {
            Point2D.Double tg = track.tangent(c.trackIdx);
            for (int side = -1; side <= 1; side += 2) {
                for (double o = -track.halfWidth + 6; o < track.halfWidth - 4; o += 9) {
                    double cx = c.px + tg.x * side * 24 + c.dirX * o, cy = c.py + tg.y * side * 24 + c.dirY * o;
                    AffineTransform at = g.getTransform();
                    g.translate(cx, cy);
                    g.rotate(Math.atan2(tg.y, tg.x));
                    g.setColor(new Color(235, 235, 230));
                    g.fill(new Rectangle2D.Double(-6, -2.5, 12, 5));
                    g.setTransform(at);
                }
            }
        }

        for (int k = 0; k < 12; k++) {
            double off = -track.halfWidth + k * track.trackWidth / 12;
            for (int row = 0; row < 2; row++) {
                Point2D.Double p = track.pointAtOffset(row, off);
                g.setColor((k + row) % 2 == 0 ? Color.WHITE : Color.BLACK);
                g.fill(new Rectangle2D.Double(p.x - 4, p.y + row * 0 - 4, 8, 8));
            }
        }

        g.setPaint(new GradientPaint(0, 0, new Color(40, 120, 180), 0, 66, new Color(90, 175, 215)));
        g.fillRect(0, 0, W, 66);
        g.setColor(new Color(196, 180, 150));
        g.fillRect(0, 62, W, 8);
        g.setColor(new Color(150, 136, 112));
        g.drawLine(0, 62, W, 62);
        Path2D.Double deck = new Path2D.Double();
        deck.moveTo(1040, 64); deck.lineTo(1078, 64); deck.lineTo(1215, -6); deck.lineTo(1177, -6); deck.closePath();
        g.setColor(new Color(0, 0, 0, 60));
        AffineTransform at = g.getTransform();
        g.translate(6, 6); g.fill(deck); g.setTransform(at);
        g.setColor(new Color(196, 70, 40));
        g.fill(deck);
        g.setColor(new Color(150, 50, 30));
        g.draw(deck);
        g.setColor(new Color(170, 58, 34));
        g.fill(new Rectangle2D.Double(1100, 18, 54, 10));
        g.dispose();
    }

    private void drawTree(Graphics2D g, double x, double y, double r) {
        g.setColor(new Color(0, 0, 0, 50));
        g.fill(new Ellipse2D.Double(x - r + 3, y - r + 3, r * 2, r * 2));
        g.setColor(new Color(66, 128, 70));
        g.fill(new Ellipse2D.Double(x - r, y - r, r * 2, r * 2));
        g.setColor(new Color(110, 170, 96));
        g.fill(new Ellipse2D.Double(x - r * 0.6, y - r * 0.7, r, r));
    }

    @Override
    protected void paintComponent(Graphics g0) {
        super.paintComponent(g0);
        Graphics2D g = (Graphics2D) g0;
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.drawImage(staticLayer, 0, 0, null);
        drawBay(g);
        drawCableCar(g);
        for (Obstacle o : obstacles) o.draw(g);
        for (Intersection c : crossings) c.drawOverlay(g, track, time);
        particles.draw(g);
        List<Skater> rs = riders;
        for (Skater s : rs) s.draw(g);
        for (Intersection c : crossings) c.drawCar(g);
        drawSkyLayer(g);
        switch (state) {
            case MENU: drawMenu(g); break;
            case COUNTDOWN: drawHud(g, rs); drawCountdown(g); break;
            case RACING: drawHud(g, rs); break;
            case FINISHED: drawHud(g, rs); drawFinish(g, rs); break;
        }
    }

    private void drawBay(Graphics2D g) {
        for (int i = 0; i < 26; i++) {
            double wx = (i * 97 + time * 22) % (W + 40) - 20, wy = 10 + (i * 37) % 46;
            g.setColor(new Color(255, 255, 255, 70 + (int) (50 * Math.sin(time * 2 + i))));
            g.draw(new Arc2D.Double(wx, wy, 16, 6, 20, 140, Arc2D.OPEN));
        }
        for (int i = 0; i < boatX.length; i++) {
            double bx = boatX[i], by = 16 + i * 16;
            int dir = boatSpd[i] > 0 ? 1 : -1;
            g.setColor(new Color(255, 255, 255, 80));
            g.draw(new Line2D.Double(bx - dir * 8, by + 2, bx - dir * 34, by + 2 + Math.sin(time) * 2));
            g.setColor(new Color(250, 250, 245));
            g.fill(new Ellipse2D.Double(bx - 9, by - 2, 18, 7));
            Path2D.Double sail = new Path2D.Double();
            sail.moveTo(bx, by - 16); sail.lineTo(bx, by + 1); sail.lineTo(bx + dir * 11, by + 1); sail.closePath();
            g.setColor(i == 1 ? new Color(240, 120, 90) : new Color(255, 255, 255));
            g.fill(sail);
        }
    }

    private void drawCableCar(Graphics2D g) {
        double x = cableCarX, y = 382;
        g.setColor(new Color(0, 0, 0, 60));
        g.fill(new RoundRectangle2D.Double(x - 30 + 5, y - 13 + 6, 60, 26, 8, 8));
        g.setColor(new Color(150, 40, 30));
        g.fill(new RoundRectangle2D.Double(x - 30, y - 13, 60, 26, 8, 8));
        g.setColor(new Color(236, 222, 190));
        g.fill(new RoundRectangle2D.Double(x - 26, y - 9, 52, 18, 6, 6));
        g.setColor(new Color(212, 170, 60));
        g.drawLine((int) x - 26, (int) y, (int) x + 26, (int) y);
        Color[] riderCols = { new Color(240, 200, 160), new Color(90, 60, 40), new Color(250, 220, 180), new Color(200, 150, 110) };
        for (int i = 0; i < 6; i++) {
            g.setColor(riderCols[i % 4]);
            g.fill(new Ellipse2D.Double(x - 24 + i * 9, y - 18, 6, 6));
            g.fill(new Ellipse2D.Double(x - 22 + i * 9, y + 12, 6, 6));
        }
        if (bellRing > 0) {
            g.setColor(new Color(255, 230, 120, (int) (200 * bellRing)));
            g.setStroke(new BasicStroke(2));
            double rr = 30 + (1 - bellRing) * 40;
            g.draw(new Ellipse2D.Double(x - rr, y - rr, rr * 2, rr * 2));
            g.setStroke(new BasicStroke(1));
            g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 13));
            g.drawString("ding ding!", (int) x - 28, (int) (y - 26 - (1 - bellRing) * 10));
        }
    }

    private void drawSkyLayer(Graphics2D g) {

        for (int i = 0; i < 3; i++) {
            double cx = (i * 520 + time * 9) % (W + 500) - 250, cy = 150 + i * 200;
            g.setPaint(new RadialGradientPaint(new Point2D.Double(cx, cy), 210, new float[] { 0f, 1f },
                    new Color[] { new Color(30, 40, 70, 34), new Color(30, 40, 70, 0) }));
            g.fill(new Ellipse2D.Double(cx - 210, cy - 210, 420, 420));
        }

        for (double[] gl : gulls) {
            double flap = Math.sin(time * 9 + gl[2] * 4) * 5;
            drawGull(g, gl[0] + 26, gl[1] + 34, flap, new Color(0, 0, 0, 45));
            drawGull(g, gl[0], gl[1], flap, new Color(250, 250, 250));
        }

        for (double[] f : fog) {
            g.setPaint(new RadialGradientPaint(new Point2D.Double(f[0], f[1]), (float) f[2], new float[] { 0f, 1f },
                    new Color[] { new Color(255, 255, 255, 70), new Color(255, 255, 255, 0) }));
            g.fill(new Ellipse2D.Double(f[0] - f[2], f[1] - f[2], f[2] * 2, f[2] * 2));
        }

        g.setPaint(new RadialGradientPaint(new Point2D.Double(0, 0), 700, new float[] { 0f, 1f },
                new Color[] { new Color(255, 210, 120, 60), new Color(255, 210, 120, 0) }));
        g.fillRect(0, 0, W, H);
    }

    private void drawGull(Graphics2D g, double x, double y, double flap, Color c) {
        g.setColor(c);
        g.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Path2D.Double p = new Path2D.Double();
        p.moveTo(x - 11, y - 6 + flap * 0.4);
        p.quadTo(x - 5, y - 6 - flap, x, y);
        p.quadTo(x + 5, y - 6 - flap, x + 11, y - 6 + flap * 0.4);
        g.draw(p);
        g.setStroke(new BasicStroke(1));
    }

    private void centerText(Graphics2D g, String s, int y) {
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void shadowText(Graphics2D g, String s, int y, Color c) {
        g.setColor(new Color(0, 0, 0, 150));
        FontMetrics fm = g.getFontMetrics();
        g.drawString(s, (W - fm.stringWidth(s)) / 2 + 3, y + 3);
        g.setColor(c);
        g.drawString(s, (W - fm.stringWidth(s)) / 2, y);
    }

    private void drawMenu(Graphics2D g) {
        g.setPaint(new GradientPaint(0, 0, new Color(20, 40, 70, 190), 0, H, new Color(120, 50, 40, 190)));
        g.fillRect(0, 0, W, H);
        double bob = Math.sin(time * 2) * 6;
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 66));
        shadowText(g, "DOWNHILL SKATE BOMBING", (int) (200 + bob), new Color(255, 200, 80));
        g.setFont(new Font("SansSerif", Font.BOLD, 20));
        shadowText(g, "EXTREME SPORTS RACING #9  —  Golden Hour Hills", 245, new Color(255, 240, 220));
        g.setFont(new Font("SansSerif", Font.PLAIN, 17));
        shadowText(g, "Bomb the hills on a longboard. Downhill stretches fly, uphill pushes hurt.", 300, Color.WHITE);
        shadowText(g, "Watch the signals: when the light flashes AMBER, cross-traffic is coming.", 326, new Color(255, 215, 120));
        g.setFont(new Font("Monospaced", Font.BOLD, 22));
        shadowText(g, "[1]  Two Players          [2]  Vs Computer", 400, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 17));
        shadowText(g, "P1: W/S push & foot-brake, A/D carve, SPACE tuck", 450, new Color(255, 170, 150));
        shadowText(g, "P2: Arrow keys, ENTER tuck", 476, new Color(150, 200, 255));
        shadowText(g, "3 laps  ·  ESC quits", 530, new Color(230, 230, 230));
    }

    private void drawCountdown(Graphics2D g) {
        String txt = countdown > 3 ? "READY" : String.valueOf((int) Math.ceil(countdown));
        double frac = countdown - Math.floor(countdown);
        g.setFont(new Font("SansSerif", Font.BOLD, (int) (90 + 40 * frac)));
        shadowText(g, txt, H / 2 + 30, new Color(255, 215, 70));
    }

    private void drawHud(Graphics2D g, List<Skater> rs) {
        if (rs.size() < 2) return;
        drawRiderHud(g, rs.get(0), 18);
        drawRiderHud(g, rs.get(1), W - 238);
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRoundRect(W / 2 - 150, 8, 300, 30, 14, 14);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 16));
        Skater lead = rs.get(0).unwrappedDistance >= rs.get(1).unwrappedDistance ? rs.get(0) : rs.get(1);
        centerText(g, String.format("TIME %6.1fs   LEAD %s", raceTime, lead.label), 29);
        if (finishGrace > 0) {
            g.setColor(new Color(255, 220, 90));
            centerText(g, String.format("Finish closes in %.0fs", finishGrace), 58);
        }
    }

    private void drawRiderHud(Graphics2D g, Skater s, int x) {
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(x, 6, 220, 74, 12, 12);
        g.setColor(s.shirt);
        g.fillRoundRect(x, 6, 8, 74, 6, 6);
        g.setColor(Color.WHITE);
        g.setFont(new Font("Monospaced", Font.BOLD, 14));
        String lapTxt = s.finished ? String.format("DONE %.1fs", s.finishTime) : "LAP " + Math.min(s.lap + 1, TOTAL_LAPS) + "/" + TOTAL_LAPS;
        g.drawString(s.label + "  " + lapTxt, x + 16, 24);
        g.drawString(String.format("%3.0f km/h", Math.abs(s.speed) * 0.16), x + 132, 24);
        g.setFont(new Font("Monospaced", Font.PLAIN, 10));
        g.drawString("HEALTH", x + 16, 42);
        g.drawString("TUCK", x + 16, 62);
        double hp = Util.clamp(s.health / 100, 0, 1);
        g.setColor(new Color(50, 50, 50));
        g.fillRoundRect(x + 64, 34, 144, 9, 6, 6);
        g.fillRoundRect(x + 64, 54, 144, 9, 6, 6);
        g.setColor(hp > 0.5 ? new Color(110, 220, 110) : hp > 0.25 ? new Color(250, 180, 50) : new Color(240, 70, 60));
        g.fillRoundRect(x + 64, 34, (int) (144 * hp), 9, 6, 6);
        g.setColor(new Color(255, 200, 70));
        g.fillRoundRect(x + 64, 54, (int) (144 * Util.clamp(s.boostFuel / 100, 0, 1)), 9, 6, 6);
        if (!s.alive) {
            g.setColor(new Color(255, 120, 100));
            g.drawString("WIPEOUT!", x + 140, 76);
        } else if (s.downTimer > 0) {
            g.setColor(new Color(255, 120, 100));
            g.drawString("KNOCKED DOWN", x + 120, 76);
        }
    }

    private void drawFinish(Graphics2D g, List<Skater> rs) {
        g.setColor(new Color(0, 0, 0, 160));
        g.fillRect(0, 0, W, H);
        Skater a = rs.get(0), b = rs.get(1);
        Skater win;
        if (a.finished && b.finished) win = a.finishTime <= b.finishTime ? a : b;
        else win = a.finished ? a : b;
        g.setFont(new Font("SansSerif", Font.BOLD | Font.ITALIC, 60));
        shadowText(g, "RACE OVER", H / 2 - 80, new Color(255, 200, 80));
        g.setFont(new Font("SansSerif", Font.BOLD, 30));
        shadowText(g, win.label + " WINS!  " + String.format("%.1fs", win.finishTime), H / 2 - 20, Color.WHITE);
        g.setFont(new Font("Monospaced", Font.PLAIN, 18));
        for (int i = 0; i < 2; i++) {
            Skater s = rs.get(i);
            shadowText(g, s.label + ": " + (s.finished ? String.format("%.1fs", s.finishTime) : "DNF") + String.format("   (off-road %.1fs)", s.offRoadTime), H / 2 + 25 + i * 26, new Color(230, 230, 230));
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
