package com.galaga;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Random;

/**
 * 게임 화면 + 터치 조작.
 * 모든 좌표는 논리 좌표(600x800)로 그리고, 화면 크기에 맞춰 축소·확대합니다.
 */
public class GameView extends View {
    static final int W = GameLogic.W, H = GameLogic.H;

    // 터치 영역 (논리 좌표)
    static final float JOY_X = 95, JOY_Y = 700, JOY_R = 70, JOY_TOUCH_R = 110;
    static final RectF MISSILE_BTN = new RectF(430, 640, 580, 700);
    static final RectF BOMB_BTN = new RectF(430, 715, 580, 775);
    static final RectF RESTART_BTN = new RectF(150, 480, 450, 540);
    static final RectF SUBMIT_BTN = new RectF(150, 560, 450, 620);

    static final String SCORE_API = "https://leeseongheon.pythonanywhere.com/api/scores";

    final GameLogic g = new GameLogic();
    final Bitmap bmpPlayer, bmpEnemy, bmpBoss;
    final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    final Path tri = new Path();
    final float[][] stars = new float[80][2];

    float scale = 1, offX = 0, offY = 0;
    long lastNs = 0;
    double acc = 0;

    int joyPid = -1;
    volatile boolean submitted = false;
    volatile String submitMsg = "";
    // 순위판(서버 TOP 5)
    volatile String[] boardLines = new String[0];
    volatile String boardStatus = "";
    boolean boardLoaded = false;

    public GameView(Context ctx) {
        super(ctx);
        g.autoFire = true; // 터치 기기는 탄 자동 발사
        bmpPlayer = BitmapFactory.decodeResource(getResources(), R.drawable.player);
        bmpEnemy = BitmapFactory.decodeResource(getResources(), R.drawable.enemy);
        bmpBoss = BitmapFactory.decodeResource(getResources(), R.drawable.boss);
        Random r = new Random(42);
        for (int i = 0; i < stars.length; i++) {
            stars[i][0] = r.nextInt(W);
            stars[i][1] = r.nextInt(H);
        }
    }

    // ---------- 그리기 ----------
    @Override
    protected void onDraw(Canvas c) {
        long now = System.nanoTime();
        if (lastNs == 0) lastNs = now;
        acc += Math.min((now - lastNs) / 1e6, 250);
        lastNs = now;
        while (acc >= 10) {
            acc -= 10;
            g.tick();
        }

        scale = Math.min(getWidth() / (float) W, getHeight() / (float) H);
        offX = (getWidth() - W * scale) / 2f;
        offY = (getHeight() - H * scale) / 2f;

        c.drawColor(Color.BLACK);
        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);
        drawGame(c);
        c.restore();

        postInvalidateOnAnimation();
    }

    void drawGame(Canvas c) {
        drawStars(c);
        if (g.gameOver) {
            drawGameOver(c);
            return;
        }

        for (GameLogic.Enemy en : g.enemies) {
            c.drawBitmap(bmpEnemy, null, new RectF(
                    (float) en.x - 22, (float) en.y, (float) en.x + 22, (float) en.y + 44), null);
            if (en.hp > 1) {
                // 탱커 적: 노란 외곽선으로 표시
                p.setStyle(Paint.Style.STROKE);
                p.setStrokeWidth(2);
                p.setColor(0xFFFFD34D);
                c.drawRect((float) en.x - 24, (float) en.y - 2, (float) en.x + 24, (float) en.y + 46, p);
            }
        }
        if (g.boss != null) drawBoss(c, g.boss);
        for (GameLogic.Item it : g.items) drawItem(c, it);
        for (GameLogic.Bullet b : g.bullets) drawBullet(c, b);

        if (g.bombCd > 0) {
            p.setColor(0x96FF6400);
            p.setStyle(Paint.Style.FILL);
            c.drawRect(0, H - 8, (float) (W * (180 - g.bombCd) / 180.0), H - 2, p);
        }

        GameLogic.Player pl = g.player;
        if (!(pl.inv > 0 && (pl.inv / 10) % 2 == 0)) {
            c.drawBitmap(bmpPlayer, null, new RectF(
                    (float) pl.x - 30, (float) pl.y - 60, (float) pl.x + 30, (float) pl.y), null);
        }

        drawHud(c);
        drawControls(c);
    }

    void drawStars(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        for (int i = 0; i < stars.length; i++) {
            boolean near = i % 2 == 1;
            float speed = near ? 1.6f : 0.6f;
            float y = (stars[i][1] + (float) g.scroll * speed) % H;
            p.setColor(near ? 0xBFDCDCFF : 0x59A0A0B4);
            float s = near ? 2 : 1;
            c.drawRect(stars[i][0], y, stars[i][0] + s, y + s, p);
        }
    }

    void drawBoss(Canvas c, GameLogic.Boss b) {
        c.drawBitmap(bmpBoss, null, new RectF(
                (float) b.x - 75, (float) b.y - 50, (float) b.x + 75, (float) b.y + 50), null);
        if (b.phase == 2) {
            p.setColor(0x3CFF0000);
            p.setStyle(Paint.Style.FILL);
            c.drawRect((float) b.x - 75, (float) b.y - 50, (float) b.x + 75, (float) b.y + 50, p);
        }
        // 체력바
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.DKGRAY);
        c.drawRect(W / 2f - 100, 35, W / 2f + 100, 45, p);
        p.setColor(b.phase == 2 ? Color.RED : Color.GREEN);
        c.drawRect(W / 2f - 100, 35, W / 2f - 100 + (float) Math.floor(200.0 * b.hp / b.maxHp), 45, p);
        text(c, "BOSS HP", W / 2f - 22, 32, 11, Color.WHITE, true, Paint.Align.LEFT);
        if (b.phase == 2) {
            text(c, "RAGE!", (float) b.x - 18, (float) b.y - 60, 13, 0xFFFFA500, true, Paint.Align.LEFT);
        }
    }

    void drawItem(Canvas c, GameLogic.Item it) {
        if ((it.tick / 5) % 2 != 0) return;
        final int[] colors = {
                0xFFFF5050, 0xFF50C8FF, 0xFF50FF78, 0xFFFF8C28,
                0xFFC878FF, 0xFFFFDC50, 0xFFFFD700, 0xFF78DCFF};
        final String[] icons = {"❤", "⚡", "🔰", "🔫", "🎯", "💣", "💰", "🧊"};
        p.setStyle(Paint.Style.FILL);
        p.setColor(colors[it.type]);
        c.drawCircle((float) it.x, (float) it.y, 10, p);
        text(c, icons[it.type], (float) it.x, (float) it.y + 4, 12, Color.WHITE, true, Paint.Align.CENTER);
    }

    void drawBullet(Canvas c, GameLogic.Bullet b) {
        if (b.fromPlayer && b.hits != null) p.setColor(0xFFC878FF);       // 관통탄
        else if (b.fromPlayer && b.dx != 0) p.setColor(0xFFFFC800);       // 미사일
        else p.setColor(b.fromPlayer ? Color.CYAN : Color.RED);
        p.setStyle(Paint.Style.FILL);
        c.drawRect((float) b.x - 2, (float) b.y, (float) b.x + 2, (float) b.y + 10, p);
    }

    void drawHud(Canvas c) {
        text(c, "SCORE: " + g.score, 10, 20, 16, Color.WHITE, true, Paint.Align.LEFT);
        text(c, "LEVEL: " + g.level, W / 2f - 30, 20, 16, Color.WHITE, true, Paint.Align.LEFT);
        text(c, "ROUND " + g.roundNo() + " · " + g.tier.name, W / 2f - 30, 40, 13, g.tier.color, true, Paint.Align.LEFT);

        // 목숨 (삼각형 아이콘)
        p.setStyle(Paint.Style.FILL);
        p.setColor(Color.CYAN);
        for (int i = 0; i < g.lives; i++) {
            float x0 = W - 30 - i * 22;
            tri.reset();
            tri.moveTo(x0, 10);
            tri.lineTo(x0 - 10, 22);
            tri.lineTo(x0 + 10, 22);
            tri.close();
            c.drawPath(tri, p);
        }

        // 활성 효과 (남은 초)
        java.util.ArrayList<String> rows = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> colors = new java.util.ArrayList<>();
        java.util.ArrayList<Integer> secs = new java.util.ArrayList<>();
        addFx(rows, colors, secs, g.player.inv, "🔰 보호막", 0xFF50FF78);
        addFx(rows, colors, secs, g.fxRapid, "⚡ 속사", 0xFF50C8FF);
        addFx(rows, colors, secs, g.fxDouble, "🔫 쌍발사", 0xFFFF8C28);
        addFx(rows, colors, secs, g.fxPierce, "🎯 관통", 0xFFC878FF);
        addFx(rows, colors, secs, g.fxScore2, "💰 점수 2배", 0xFFFFD700);
        addFx(rows, colors, secs, g.fxSlow, "🧊 감속", 0xFF78DCFF);
        for (int i = 0; i < rows.size(); i++) {
            text(c, rows.get(i) + " " + secs.get(i) + "s", 10, 62 + i * 18, 13, colors.get(i), true, Paint.Align.LEFT);
        }

        if (g.combo >= 2) {
            text(c, "COMBO x" + g.comboMul() + " (" + g.combo + ")", W - 180, 58, 14, 0xFFFF7FD4, true, Paint.Align.LEFT);
        }

        if (g.bombCd <= 0) {
            text(c, "BOMB READY", 10, H - 14, 13, 0xFFFFA000, true, Paint.Align.LEFT);
        }

        if (g.banner > 0) {
            text(c, "STAGE " + g.stageNo(), W / 2f, H / 2f - 140, 30, Color.WHITE, true, Paint.Align.CENTER);
            text(c, g.tier.name + " 난이도", W / 2f, H / 2f - 108, 22, g.tier.color, true, Paint.Align.CENTER);
        }
        if (g.bossStage && g.boss != null && GameLogic.bossEntering(g.boss)) {
            text(c, "⚠ BOSS INCOMING ⚠", W / 2f, H / 2f, 26, Color.MAGENTA, true, Paint.Align.CENTER);
        }
    }

    void addFx(java.util.List<String> rows, java.util.List<Integer> colors, java.util.List<Integer> secs,
               int ticks, String label, int color) {
        if (ticks > 0) {
            rows.add(label);
            colors.add(color);
            secs.add((int) Math.ceil(ticks / 100.0));
        }
    }

    void drawControls(Canvas c) {
        // 조이스틱
        p.setStyle(Paint.Style.FILL);
        p.setColor(0x33FFFFFF);
        c.drawCircle(JOY_X, JOY_Y, JOY_R, p);
        p.setColor(0x88FFFFFF);
        c.drawCircle(JOY_X + (float) g.joyX * JOY_R, JOY_Y + (float) g.joyY * JOY_R, 28, p);

        // 미사일 / 폭탄 버튼
        button(c, MISSILE_BTN, "🚀 미사일", g.keyZ);
        button(c, BOMB_BTN, "💣 폭탄", g.bombCd > 0);
    }

    void button(Canvas c, RectF r, String label, boolean pressed) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(pressed ? 0x88445588 : 0x66202038);
        c.drawRoundRect(r, 12, 12, p);
        text(c, label, r.centerX(), r.centerY() + 6, 18, Color.WHITE, true, Paint.Align.CENTER);
    }

    void drawGameOver(Canvas c) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(0xB4000000);
        c.drawRect(0, 0, W, H, p);
        if (!boardLoaded) loadBoard();
        text(c, "🏆 순위 TOP 5", W / 2f, 150, 22, 0xFFFFD34D, true, Paint.Align.CENTER);
        if (boardLines.length == 0) {
            text(c, boardStatus, W / 2f, 185, 16, Color.WHITE, false, Paint.Align.CENTER);
        }
        for (int i = 0; i < boardLines.length; i++) {
            text(c, boardLines[i], W / 2f, 185 + i * 24, 18, Color.WHITE, false, Paint.Align.CENTER);
        }
        text(c, "GAME OVER", W / 2f, H / 2f - 30, 48, Color.RED, true, Paint.Align.CENTER);
        text(c, "SCORE: " + g.score, W / 2f, H / 2f + 20, 24, Color.WHITE, true, Paint.Align.CENTER);

        button(c, RESTART_BTN, "다시하기", false);
        button(c, SUBMIT_BTN, submitted ? "등록 완료" : "점수 등록", submitted);
        text(c, submitMsg, W / 2f, 660, 16, Color.WHITE, false, Paint.Align.CENTER);
    }

    void text(Canvas c, String s, float x, float y, float size, int color, boolean bold, Paint.Align align) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(color);
        p.setTextSize(size);
        p.setTypeface(bold ? android.graphics.Typeface.DEFAULT_BOLD : android.graphics.Typeface.DEFAULT);
        p.setTextAlign(align);
        c.drawText(s, x, y, p);
    }

    // ---------- 터치 ----------
    float toX(float x) { return (x - offX) / scale; }

    float toY(float y) { return (y - offY) / scale; }

    static boolean inRect(RectF r, float x, float y) { return r.contains(x, y); }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        int idx = ev.getActionIndex();
        boolean releasing = action == MotionEvent.ACTION_UP
                || action == MotionEvent.ACTION_POINTER_UP
                || action == MotionEvent.ACTION_CANCEL;
        int releasedId = releasing ? ev.getPointerId(idx) : -1;

        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            onPress(ev.getPointerId(idx), toX(ev.getX(idx)), toY(ev.getY(idx)));
        }

        boolean missile = false, joyHeld = false;
        for (int i = 0; i < ev.getPointerCount(); i++) {
            int id = ev.getPointerId(i);
            if (id == releasedId) continue;
            float x = toX(ev.getX(i)), y = toY(ev.getY(i));
            if (id == joyPid) {
                joyHeld = true;
                setJoy(x, y);
            }
            if (inRect(MISSILE_BTN, x, y)) missile = true;
        }
        if (!joyHeld) {
            joyPid = -1;
            g.joyX = 0;
            g.joyY = 0;
        }
        g.keyZ = missile;
        invalidate();
        return true;
    }

    void onPress(int id, float x, float y) {
        if (g.gameOver) {
            if (inRect(RESTART_BTN, x, y)) {
                submitted = false;
                submitMsg = "";
                boardLoaded = false;
                g.newGame();
            } else if (inRect(SUBMIT_BTN, x, y) && !submitted) {
                submit();
            }
            return;
        }
        if (inRect(BOMB_BTN, x, y)) {
            if (g.bombCd <= 0) {
                g.triggerBomb();
                g.bombCd = 180;
            }
            return;
        }
        float dx = x - JOY_X, dy = y - JOY_Y;
        if (joyPid == -1 && Math.hypot(dx, dy) <= JOY_TOUCH_R) {
            joyPid = id;
            setJoy(x, y);
        }
    }

    void setJoy(float x, float y) {
        double dx = x - JOY_X, dy = y - JOY_Y;
        double d = Math.hypot(dx, dy);
        if (d > JOY_R) {
            dx = dx / d * JOY_R;
            dy = dy / d * JOY_R;
        }
        g.joyX = dx / JOY_R;
        g.joyY = dy / JOY_R;
    }

    /** 점수를 PythonAnywhere 서버에 저장 (네트워크라서 별도 스레드) */
    void submit() {
        submitted = true;
        submitMsg = "등록 중...";
        final int score = g.score;
        new Thread(() -> {
            String msg;
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(SCORE_API).openConnection();
                con.setRequestMethod("POST");
                con.setDoOutput(true);
                con.setConnectTimeout(8000);
                con.setReadTimeout(8000);
                con.setRequestProperty("Content-Type", "application/json");
                byte[] body = ("{\"name\":\"PLAYER\",\"score\":" + score + "}").getBytes("UTF-8");
                try (OutputStream os = con.getOutputStream()) {
                    os.write(body);
                }
                int code = con.getResponseCode();
                msg = code == 200 ? "점수가 등록되었습니다." : "등록 실패 (" + code + ")";
                con.disconnect();
            } catch (Exception e) {
                submitted = false;
                msg = "등록 실패: 네트워크를 확인하세요.";
            }
            submitMsg = msg;
            boardLoaded = false; // 등록 후 순위를 다시 불러옴
            postInvalidate();
        }).start();
    }

    /** 서버에서 상위 5명 순위를 받아 boardLines에 저장 */
    void loadBoard() {
        boardLoaded = true;
        boardStatus = "순위 불러오는 중...";
        new Thread(() -> {
            String status;
            String[] lines = new String[0];
            try {
                HttpURLConnection con = (HttpURLConnection) new URL(SCORE_API).openConnection();
                con.setConnectTimeout(8000);
                con.setReadTimeout(8000);
                java.io.InputStream in = con.getInputStream();
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] tmp = new byte[4096];
                int n;
                while ((n = in.read(tmp)) != -1) buf.write(tmp, 0, n);
                in.close();
                con.disconnect();
                org.json.JSONArray arr = new org.json.JSONArray(buf.toString("UTF-8"));
                int count = Math.min(5, arr.length());
                lines = new String[count];
                for (int i = 0; i < count; i++) {
                    org.json.JSONObject o = arr.getJSONObject(i);
                    lines[i] = (i + 1) + ". " + o.getString("name") + "  " + o.getInt("score");
                }
                status = arr.length() == 0 ? "아직 기록이 없습니다." : "";
            } catch (Exception e) {
                status = "순위를 불러오지 못했습니다.";
            }
            boardLines = lines;
            boardStatus = status;
            postInvalidate();
        }).start();
    }
}
