package app.shooter;

import android.app.Activity;
import android.os.Bundle;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.content.pm.ActivityInfo;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.Random;

/**
 * NEON OUTPOST
 * المرحلة الأولى: أساس اللعبة ومحرك الرسم والتحكم والإطلاق التلقائي.
 * التقنية: Java Native Android + Custom View + Canvas.
 */
public class MainActivity extends Activity {

    private GameView gameView;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN
        );
        setRequestedOrientation(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);

        gameView = new GameView();
        setContentView(gameView);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (gameView != null) gameView.pauseGame();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (gameView != null) gameView.resumeGame();
    }

    private class GameView extends View {

        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Random random = new Random();

        private final ArrayList<Enemy> enemies = new ArrayList<>();
        private final ArrayList<Bullet> bullets = new ArrayList<>();
        private final ArrayList<Particle> particles = new ArrayList<>();

        private float screenW, screenH;
        private float playerX, playerY;
        private float playerRadius = 23f;
        private float joystickX, joystickY;
        private float joyKnobX, joyKnobY;
        private float moveX, moveY;
        private float joyRadius = 65f;
        private boolean joystickActive = false;
        private int activePointerId = -1;

        private float playerHealth = 100f;
        private float playerMaxHealth = 100f;
        private int score = 0; // النقاط المتبقية قبل تحويل كل 100 نقطة إلى كوين
        private int totalScore = 0;
        private int coins = 0;
        private int wave = 1;
        private int kills = 0;

        private long lastFrameTime = 0;
        private long lastShotTime = 0;
        private long lastSpawnTime = 0;
        private long lastDamageTime = 0;
        private boolean running = true;
        private boolean gameOver = false;

        private float shotInterval = 520f;
        private float bulletSpeed = 620f;
        private float enemySpawnInterval = 1900f;

        GameView() {
            super(MainActivity.this);
            setLayerType(View.LAYER_TYPE_SOFTWARE, null);
            setFocusable(true);
        }

        void pauseGame() {
            running = false;
        }

        void resumeGame() {
            if (!gameOver) {
                running = true;
                lastFrameTime = System.currentTimeMillis();
                postInvalidate();
            }
        }

        @Override
        protected void onSizeChanged(int w, int h, int oldw, int oldh) {
            screenW = w;
            screenH = h;
            playerX = w * 0.5f;
            playerY = h * 0.5f;
            joystickX = 105f;
            joystickY = h - 105f;
            joyKnobX = joystickX;
            joyKnobY = joystickY;
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (screenW <= 0 || screenH <= 0) {
                screenW = getWidth();
                screenH = getHeight();
                playerX = screenW * 0.5f;
                playerY = screenH * 0.5f;
                joystickX = 105f;
                joystickY = screenH - 105f;
                joyKnobX = joystickX;
                joyKnobY = joystickY;
            }

            long now = System.currentTimeMillis();
            float dt = lastFrameTime == 0 ? 0.016f : Math.min(0.04f, (now - lastFrameTime) / 1000f);
            lastFrameTime = now;

            if (running && !gameOver) updateGame(dt, now);

            drawBackground(canvas);
            drawPickupsAndEffects(canvas);
            drawBullets(canvas);
            drawEnemies(canvas);
            drawPlayer(canvas);
            drawHud(canvas);
            drawJoystick(canvas);

            if (gameOver) drawGameOver(canvas);

            if (running && !gameOver) postInvalidateDelayed(16);
        }

        private void updateGame(float dt, long now) {
            // حركة اللاعب بعصا التحكم
            float playerSpeed = 285f;
            playerX += moveX * playerSpeed * dt;
            playerY += moveY * playerSpeed * dt;
            playerX = clamp(playerX, playerRadius + 8, screenW - playerRadius - 8);
            playerY = clamp(playerY, playerRadius + 8, screenH - playerRadius - 8);

            // إنشاء الأعداء
            if (now - lastSpawnTime >= enemySpawnInterval) {
                spawnEnemy();
                lastSpawnTime = now;
            }

            // تصعيد تدريجي بسيط للموجات في هذه المرحلة
            if (kills >= wave * 12) {
                wave++;
                enemySpawnInterval = Math.max(650f, 1900f - (wave - 1) * 95f);
            }

            // إطلاق تلقائي على أقرب عدو
            Enemy target = findNearestEnemy();
            if (target != null && now - lastShotTime >= shotInterval) {
                fireAt(target);
                lastShotTime = now;
            }

            // تحديث الطلقات والاصطدام
            Iterator<Bullet> bulletIterator = bullets.iterator();
            while (bulletIterator.hasNext()) {
                Bullet b = bulletIterator.next();
                b.x += b.vx * dt;
                b.y += b.vy * dt;
                b.life -= dt;

                boolean hit = false;
                Iterator<Enemy> enemyIterator = enemies.iterator();
                while (enemyIterator.hasNext()) {
                    Enemy e = enemyIterator.next();
                    if (distance(b.x, b.y, e.x, e.y) < e.radius + b.radius) {
                        e.health -= b.damage;
                        hit = true;
                        addBurst(b.x, b.y, 5);
                        if (e.health <= 0) {
                            score += e.points;
                            totalScore += e.points;
                            kills++;
                            coins += score / 100;
                            score %= 100;
                            addBurst(e.x, e.y, 12);
                            enemyIterator.remove();
                        }
                        break;
                    }
                }
                if (hit || b.life <= 0 || b.x < -30 || b.x > screenW + 30 ||
                        b.y < -30 || b.y > screenH + 30) {
                    bulletIterator.remove();
                }
            }

            // حركة الأعداء باتجاه اللاعب والاصطدام
            Iterator<Enemy> enemyIterator = enemies.iterator();
            while (enemyIterator.hasNext()) {
                Enemy e = enemyIterator.next();
                float dx = playerX - e.x;
                float dy = playerY - e.y;
                float d = Math.max(1f, (float) Math.sqrt(dx * dx + dy * dy));
                e.x += (dx / d) * e.speed * dt;
                e.y += (dy / d) * e.speed * dt;

                if (d < playerRadius + e.radius && now - lastDamageTime > 650) {
                    playerHealth -= e.contactDamage;
                    lastDamageTime = now;
                    addBurst(playerX, playerY, 8);
                    if (playerHealth <= 0) {
                        playerHealth = 0;
                        gameOver = true;
                    }
                }
            }

            Iterator<Particle> particleIterator = particles.iterator();
            while (particleIterator.hasNext()) {
                Particle p = particleIterator.next();
                p.x += p.vx * dt;
                p.y += p.vy * dt;
                p.life -= dt;
                if (p.life <= 0) particleIterator.remove();
            }
        }

        private void spawnEnemy() {
            if (enemies.size() >= 65) return;

            float x, y;
            int side = random.nextInt(4);
            if (side == 0) { x = random.nextFloat() * screenW; y = -25; }
            else if (side == 1) { x = screenW + 25; y = random.nextFloat() * screenH; }
            else if (side == 2) { x = random.nextFloat() * screenW; y = screenH + 25; }
            else { x = -25; y = random.nextFloat() * screenH; }

            float health = 30f + wave * 3f;
            float speed = 65f + Math.min(55f, wave * 2.2f);
            float radius = 15f;
            int points = 12;
            int type = random.nextInt(10);

            if (type < 2) { // عدو سريع
                health *= 0.65f;
                speed *= 1.55f;
                radius = 12f;
                points = 16;
            } else if (type == 2) { // عدو مدرع
                health *= 2.5f;
                speed *= 0.65f;
                radius = 21f;
                points = 30;
            }

            enemies.add(new Enemy(x, y, health, speed, radius, points));
        }

        private Enemy findNearestEnemy() {
            Enemy nearest = null;
            float best = Float.MAX_VALUE;
            for (Enemy e : enemies) {
                float d = distance(playerX, playerY, e.x, e.y);
                if (d < best) {
                    best = d;
                    nearest = e;
                }
            }
            return nearest;
        }

        private void fireAt(Enemy target) {
            float dx = target.x - playerX;
            float dy = target.y - playerY;
            float d = Math.max(1f, (float) Math.sqrt(dx * dx + dy * dy));
            bullets.add(new Bullet(playerX, playerY,
                    dx / d * bulletSpeed, dy / d * bulletSpeed, 18f));
        }

        private void addBurst(float x, float y, int count) {
            for (int i = 0; i < count; i++) {
                double a = random.nextDouble() * Math.PI * 2;
                float speed = 35f + random.nextFloat() * 150f;
                particles.add(new Particle(x, y,
                        (float) Math.cos(a) * speed,
                        (float) Math.sin(a) * speed));
            }
        }

        private void drawBackground(Canvas c) {
            c.drawColor(Color.rgb(9, 14, 25));
            paint.setColor(Color.rgb(20, 31, 48));
            paint.setStrokeWidth(1f);
            float grid = 54f;
            for (float x = 0; x < screenW; x += grid) c.drawLine(x, 0, x, screenH, paint);
            for (float y = 0; y < screenH; y += grid) c.drawLine(0, y, screenW, y, paint);

            paint.setColor(Color.rgb(18, 34, 48));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(2f);
            c.drawCircle(screenW * 0.5f, screenH * 0.5f, 145f, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void drawPlayer(Canvas c) {
            // ظل
            paint.setColor(0x55000000);
            c.drawCircle(playerX + 3, playerY + 5, playerRadius + 2, paint);

            paint.setColor(Color.rgb(30, 125, 255));
            c.drawCircle(playerX, playerY, playerRadius, paint);
            paint.setColor(Color.rgb(115, 205, 255));
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3f);
            c.drawCircle(playerX, playerY, playerRadius - 5, paint);
            paint.setStyle(Paint.Style.FILL);

            // اتجاه بصري بسيط
            paint.setColor(Color.WHITE);
            c.drawCircle(playerX + 7, playerY - 5, 4, paint);
        }

        private void drawEnemies(Canvas c) {
            for (Enemy e : enemies) {
                paint.setColor(e.radius > 18 ? Color.rgb(180, 70, 65) : Color.rgb(225, 75, 95));
                c.drawCircle(e.x, e.y, e.radius, paint);

                paint.setColor(Color.rgb(55, 20, 30));
                c.drawCircle(e.x - 5, e.y - 3, 2.5f, paint);
                c.drawCircle(e.x + 5, e.y - 3, 2.5f, paint);

                // شريط صحة العدو
                paint.setColor(0xAA260D18);
                c.drawRoundRect(e.x - e.radius, e.y - e.radius - 9,
                        e.x + e.radius, e.y - e.radius - 4, 3, 3, paint);
                paint.setColor(Color.rgb(100, 235, 125));
                float ratio = Math.max(0, e.health / e.maxHealth);
                c.drawRoundRect(e.x - e.radius, e.y - e.radius - 9,
                        e.x - e.radius + (e.radius * 2 * ratio),
                        e.y - e.radius - 4, 3, 3, paint);
            }
        }

        private void drawBullets(Canvas c) {
            for (Bullet b : bullets) {
                paint.setColor(Color.rgb(255, 220, 95));
                c.drawCircle(b.x, b.y, b.radius + 2, paint);
                paint.setColor(Color.WHITE);
                c.drawCircle(b.x, b.y, b.radius, paint);
            }
        }

        private void drawPickupsAndEffects(Canvas c) {
            for (Particle p : particles) {
                int alpha = (int) (255 * Math.max(0, Math.min(1, p.life / 0.35f)));
                paint.setColor((alpha << 24) | 0x00FFB45C);
                c.drawCircle(p.x, p.y, 3f, paint);
            }
        }

        private void drawHud(Canvas c) {
            paint.setColor(0xCC101A2A);
            c.drawRoundRect(18, 16, 245, 82, 15, 15, paint);

            paint.setColor(Color.WHITE);
            paint.setTextSize(19);
            paint.setFakeBoldText(true);
            c.drawText("NEON OUTPOST", 31, 41, paint);
            paint.setTextSize(13);
            paint.setFakeBoldText(false);
            c.drawText("WAVE " + wave + "    KILLS " + kills, 31, 64, paint);

            // الصحة
            paint.setColor(0xCC101A2A);
            c.drawRoundRect(18, 91, 220, 108, 8, 8, paint);
            paint.setColor(Color.rgb(235, 65, 85));
            c.drawRoundRect(18, 91, 18 + 202 * (playerHealth / playerMaxHealth),
                    108, 8, 8, paint);

            paint.setColor(Color.WHITE);
            paint.setTextSize(16);
            paint.setFakeBoldText(true);
            c.drawText("SCORE " + totalScore + "     COINS " + coins, screenW - 245, 38, paint);
            paint.setFakeBoldText(false);
        }

        private void drawJoystick(Canvas c) {
            paint.setColor(0x443F8DCA);
            c.drawCircle(joystickX, joystickY, joyRadius, paint);
            paint.setColor(0x887CBFFF);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            c.drawCircle(joystickX, joystickY, joyRadius, paint);
            paint.setStyle(Paint.Style.FILL);

            paint.setColor(0xCC58A6FF);
            c.drawCircle(joyKnobX, joyKnobY, 27, paint);
            paint.setColor(0xAAFFFFFF);
            c.drawCircle(joyKnobX, joyKnobY, 10, paint);
        }

        private void drawGameOver(Canvas c) {
            paint.setColor(0xCC050912);
            c.drawRect(0, 0, screenW, screenH, paint);
            paint.setColor(Color.WHITE);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(38);
            paint.setFakeBoldText(true);
            c.drawText("OUTPOST LOST", screenW / 2, screenH / 2 - 20, paint);
            paint.setTextSize(19);
            paint.setFakeBoldText(false);
            c.drawText("KILLS: " + kills + "     SCORE: " + totalScore + "     COINS: " + coins,
                    screenW / 2, screenH / 2 + 22, paint);
            c.drawText("أعد تشغيل اللعبة لبدء محاولة جديدة",
                    screenW / 2, screenH / 2 + 58, paint);
            paint.setTextAlign(Paint.Align.LEFT);
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();
            int index = event.getActionIndex();
            float x = event.getX(index);
            float y = event.getY(index);

            if (gameOver) return true;

            switch (action) {
                case MotionEvent.ACTION_DOWN:
                case MotionEvent.ACTION_POINTER_DOWN:
                    if (!joystickActive && x < screenW * 0.42f && y > screenH * 0.42f) {
                        joystickActive = true;
                        activePointerId = event.getPointerId(index);
                        updateJoystick(x, y);
                        return true;
                    }
                    return true;

                case MotionEvent.ACTION_MOVE:
                    if (joystickActive) {
                        int pointerIndex = event.findPointerIndex(activePointerId);
                        if (pointerIndex >= 0) {
                            updateJoystick(event.getX(pointerIndex), event.getY(pointerIndex));
                        }
                    }
                    return true;

                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_POINTER_UP:
                case MotionEvent.ACTION_CANCEL:
                    if (joystickActive && event.getPointerId(index) == activePointerId) {
                        joystickActive = false;
                        activePointerId = -1;
                        moveX = 0;
                        moveY = 0;
                        joyKnobX = joystickX;
                        joyKnobY = joystickY;
                    }
                    return true;
            }
            return true;
        }

        private void updateJoystick(float x, float y) {
            float dx = x - joystickX;
            float dy = y - joystickY;
            float d = (float) Math.sqrt(dx * dx + dy * dy);
            if (d > joyRadius) {
                dx = dx / d * joyRadius;
                dy = dy / d * joyRadius;
            }
            joyKnobX = joystickX + dx;
            joyKnobY = joystickY + dy;
            moveX = dx / joyRadius;
            moveY = dy / joyRadius;

            float magnitude = (float) Math.sqrt(moveX * moveX + moveY * moveY);
            if (magnitude > 1f) {
                moveX /= magnitude;
                moveY /= magnitude;
            }
        }

        private float clamp(float value, float min, float max) {
            return Math.max(min, Math.min(max, value));
        }

        private float distance(float x1, float y1, float x2, float y2) {
            float dx = x1 - x2;
            float dy = y1 - y2;
            return (float) Math.sqrt(dx * dx + dy * dy);
        }

        private class Enemy {
            float x, y, health, maxHealth, speed, radius, contactDamage;
            int points;
            Enemy(float x, float y, float health, float speed, float radius, int points) {
                this.x = x; this.y = y;
                this.health = health; this.maxHealth = health;
                this.speed = speed; this.radius = radius;
                this.points = points;
                this.contactDamage = radius > 18 ? 13f : 8f;
            }
        }

        private class Bullet {
            float x, y, vx, vy, radius, damage = 18f, life = 2.2f;
            Bullet(float x, float y, float vx, float vy, float radius) {
                this.x = x; this.y = y; this.vx = vx; this.vy = vy; this.radius = radius;
            }
        }

        private class Particle {
            float x, y, vx, vy, life = 0.35f;
            Particle(float x, float y, float vx, float vy) {
                this.x = x; this.y = y; this.vx = vx; this.vy = vy;
            }
        }
    }
}