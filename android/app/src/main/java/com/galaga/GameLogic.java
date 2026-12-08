package com.galaga;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Random;

/**
 * 갤러그 게임 규칙 (Android 의존 없음).
 * static/game.js 와 같은 수치·처리 순서를 따릅니다. 1틱 = 10ms.
 */
public class GameLogic {
    public static final int W = 600, H = 800;
    public static final int STAGES_PER_ROUND = 9;

    // 아이템 종류
    public static final int IT_LIFE = 0, IT_RAPID = 1, IT_SHIELD = 2, IT_DOUBLE = 3,
            IT_PIERCE = 4, IT_BOMB = 5, IT_SCORE2 = 6, IT_SLOW = 7;
    static final int[] ITEM_WEIGHTS = {15, 15, 10, 15, 12, 10, 12, 11};

    /** 난이도: shootMul 발사 빈도, speedMul 이동 속도, hpMul 보스 체력 */
    public static final class Tier {
        public final String name;
        public final double shootMul, speedMul, hpMul;
        public final int weight, color;

        Tier(String name, double shootMul, double speedMul, double hpMul, int weight, int color) {
            this.name = name;
            this.shootMul = shootMul;
            this.speedMul = speedMul;
            this.hpMul = hpMul;
            this.weight = weight;
            this.color = color;
        }
    }

    public static final Tier[] TIERS = {
            new Tier("쉬움", 0.75, 0.85, 0.8, 3, 0xFF7FFF7F),
            new Tier("보통", 1.0, 1.0, 1.0, 4, 0xFFFFD34D),
            new Tier("어려움", 1.3, 1.2, 1.3, 3, 0xFFFF6B6B),
    };

    public static final class Enemy {
        public double x, y;
        public int hp = 1, points = 100;
        public boolean active = true;
        /** 돌격 적: 대열에서 빠져나와 플레이어 쪽으로 내려옴 */
        public boolean diving;

        public Enemy(double x, double y) { this.x = x; this.y = y; }
    }

    public static final class Boss {
        public double x = W / 2.0, y = -80, targetY = 100;
        public int hp, maxHp, points;
        public int phase = 1, moveDir = 1, moveTick = 0, entranceTick = 60;
    }

    public static final class Bullet {
        public double x, y, dx, dy;
        public boolean fromPlayer, active = true;
        /** 관통탄이면 이미 맞춘 대상을 기록. 일반탄이면 null */
        public HashSet<Object> hits;
    }

    public static final class Item {
        public double x, y;
        public int type, tick;
        public boolean active = true;
    }

    public static final class Player {
        public double x = W / 2.0, y = H - 80;
        public int inv;
    }

    // ---- 상태 (화면에서 읽음) ----
    public int score, level = 1, lives = 3;
    public boolean gameOver;
    public Player player = new Player();
    public ArrayList<Enemy> enemies = new ArrayList<>();
    public ArrayList<Bullet> bullets = new ArrayList<>();
    public ArrayList<Item> items = new ArrayList<>();
    public Boss boss;
    public boolean bossStage;
    public Tier tier;
    public int banner;
    public double scroll;
    public int fxRapid, fxDouble, fxPierce, fxScore2, fxSlow;
    public int bombCd, shootCd, missileCd;
    public int combo, comboTimer, diveTimer;

    // ---- 입력 (화면에서 씀) ----
    public boolean keyLeft, keyRight, keyUp, keyDown, keySpace, keyZ;
    public boolean autoFire;
    /** 조이스틱 방향, -1 ~ 1 */
    public double joyX, joyY;

    private int enemyDir = 1, enemyMoveTimer, enemyShootTimer;
    private final Random rnd;

    public GameLogic() { this(System.nanoTime()); }

    public GameLogic(long seed) {
        rnd = new Random(seed);
        newGame();
    }

    public void newGame() {
        score = 0;
        level = 1;
        lives = 3;
        gameOver = false;
        player = new Player();
        bullets = new ArrayList<>();
        items = new ArrayList<>();
        boss = null;
        bossStage = false;
        enemyDir = 1;
        enemyMoveTimer = 0;
        enemyShootTimer = 0;
        bombCd = shootCd = missileCd = 0;
        fxRapid = fxDouble = fxPierce = fxScore2 = fxSlow = 0;
        scroll = 0;
        joyX = joyY = 0;
        combo = comboTimer = diveTimer = 0;
        spawnEnemies();
        beginStage();
    }

    // ---- 단계 / 라운드 ----
    public int roundNo() { return (level - 1) / STAGES_PER_ROUND + 1; }
    public int stageNo() { return (level - 1) % STAGES_PER_ROUND + 1; }
    public double roundMul() { return 1 + 0.35 * (roundNo() - 1); }

    /** 단계가 시작될 때 난이도를 무작위로 뽑고 배너를 띄움 */
    public void beginStage() {
        tier = TIERS[pickWeighted(TIERS_WEIGHTS())];
        banner = 250;
    }

    private int[] TIERS_WEIGHTS() {
        int[] w = new int[TIERS.length];
        for (int i = 0; i < TIERS.length; i++) w[i] = TIERS[i].weight;
        return w;
    }

    private int pickWeighted(int[] weights) {
        int total = 0;
        for (int w : weights) total += w;
        int r = rnd.nextInt(total);
        for (int i = 0; i < weights.length; i++) {
            r -= weights[i];
            if (r < 0) return i;
        }
        return weights.length - 1;
    }

    public void addScore(int pts) { score += fxScore2 > 0 ? pts * 2 : pts; }

    void spawnEnemies() {
        enemies = new ArrayList<>();
        for (int r = 0; r < 4; r++)
            for (int c = 0; c < 8; c++) {
                Enemy en = new Enemy(50 + c * 68, 80 + r * 56);
                // 4단계부터 일부 적은 체력 2 (탱커)
                if (level >= 4 && rnd.nextDouble() < 0.25) en.hp = 2;
                enemies.add(en);
            }
    }

    /** 콤보 배율: 1~3연속 x1, 4~6 x2 ... 최대 x5 */
    public int comboMul() {
        return combo <= 0 ? 1 : Math.min(5, 1 + (combo - 1) / 3);
    }

    /** 적 처치 공통 처리 (점수 · 콤보 · 아이템) */
    public void killEnemy(Enemy en) {
        en.active = false;
        combo++;
        comboTimer = 150;
        addScore(en.points * comboMul());
        maybeDropItem(en.x, en.y);
    }

    public Boss makeBoss() {
        Boss b = new Boss();
        b.maxHp = (int) Math.round((10 + level * 5) * tier.hpMul * roundMul());
        b.hp = b.maxHp;
        b.points = 1000 + level * 500;
        return b;
    }

    static boolean bossEntering(Boss b) { return b.entranceTick > 0; }

    Bullet bullet(double x, double y, boolean fromPlayer, double dx, double dy) {
        Bullet b = new Bullet();
        b.x = x;
        b.y = y;
        b.dx = dx;
        b.dy = dy;
        b.fromPlayer = fromPlayer;
        b.hits = (fromPlayer && fxPierce > 0) ? new HashSet<Object>() : null;
        return b;
    }

    Bullet bullet(double x, double y, boolean fromPlayer) {
        return bullet(x, y, fromPlayer, 0, fromPlayer ? -12 : 5);
    }

    void maybeDropItem(double x, double y) {
        if (rnd.nextDouble() < 0.20) {
            Item it = new Item();
            it.x = x;
            it.y = y;
            it.type = pickWeighted(ITEM_WEIGHTS);
            items.add(it);
        }
    }

    public void applyItem(int type) {
        switch (type) {
            case IT_LIFE:   if (lives < 5) lives++; break;
            case IT_RAPID:  fxRapid = 300; break;
            case IT_SHIELD: player.inv = Math.max(player.inv, 180); break;
            case IT_DOUBLE: fxDouble = 300; break;
            case IT_PIERCE: fxPierce = 300; break;
            case IT_BOMB:   bombCd = 0; break;
            case IT_SCORE2: fxScore2 = 1000; break;
            case IT_SLOW:   fxSlow = 500; break;
            default: break;
        }
    }

    void loseLife() {
        lives--;
        if (lives <= 0) gameOver = true;
    }

    public void killBoss() {
        boss = null;
        addScore(2000);
        level++;
        bossStage = false;
        spawnEnemies();
        beginStage();
    }

    /** 보스에 1 데미지. 처치되면 true */
    boolean damageBoss() {
        boss.hp--;
        if (boss.hp <= 0) {
            killBoss();
            return true;
        }
        return false;
    }

    // ---- 적 / 보스 ----
    void updateEnemies() {
        // 돌격 적: 2단계부터 일정 간격으로 하나가 대열에서 빠져나옴
        if (level >= 2) {
            diveTimer++;
            int interval = Math.max(90, (int) Math.round(240 / (tier.shootMul * roundMul())));
            if (diveTimer >= interval) {
                diveTimer = 0;
                ArrayList<Enemy> cands = new ArrayList<>();
                for (Enemy e : enemies) if (e.active && !e.diving) cands.add(e);
                if (!cands.isEmpty()) cands.get(rnd.nextInt(cands.size())).diving = true;
            }
        }
        for (Enemy en : enemies) {
            if (!en.diving) continue;
            double dxT = player.x - en.x;
            en.x += Math.signum(dxT) * Math.min(Math.abs(dxT), 1.8);
            en.y += 2.6;
            if (en.y > H + 20) en.active = false;
        }

        double slowMul = fxSlow > 0 ? 2 : 1;
        int baseSpeed = 15 - Math.min(level * 2, 10);
        int speed = Math.max(2, (int) Math.round(baseSpeed * slowMul / (tier.speedMul * roundMul())));

        enemyMoveTimer++;
        if (enemyMoveTimer >= speed) {
            enemyMoveTimer = 0;
            boolean hitWall = false;
            for (Enemy en : enemies) {
                if (en.diving) continue;
                en.x += enemyDir * 8;
                if (en.x < 20 || en.x > W - 20) hitWall = true;
            }
            if (hitWall) {
                enemyDir = -enemyDir;
                for (Enemy en : enemies) if (!en.diving) en.y += 20;
            }
            for (Enemy en : enemies) {
                if (!en.diving && en.y > H - 80) {
                    gameOver = true;
                    return;
                }
            }
        }

        int baseInterval = Math.max(60 - level * 5, 20);
        int interval = Math.max(8, (int) Math.round(baseInterval * slowMul / (tier.shootMul * roundMul())));
        enemyShootTimer++;
        if (enemyShootTimer >= interval && !enemies.isEmpty()) {
            enemyShootTimer = 0;
            Enemy shooter = enemies.get(rnd.nextInt(enemies.size()));
            bullets.add(bullet(shooter.x, shooter.y + 44, false));
        }
    }

    void updateBoss() {
        Boss b = boss;
        if (b == null) return;

        if (bossEntering(b)) {
            if (b.y < b.targetY) b.y += 4;
            else {
                b.y = b.targetY;
                b.entranceTick = 0;
            }
            return;
        }

        b.phase = b.hp <= b.maxHp / 2 ? 2 : 1;
        b.moveTick++;
        double slowMul = fxSlow > 0 ? 0.5 : 1;
        int baseSpeed = b.phase == 2 ? 2 + level / 2 : 1 + level / 3;
        double speed = baseSpeed * tier.speedMul * roundMul() * slowMul;

        b.x += b.moveDir * speed;
        if (b.phase == 2) {
            b.y += (int) (Math.sin(b.moveTick * 0.04) * 1.5); // JS Math.trunc 과 같음
            b.y = clamp(b.y, 80, 250);
        }
        if (b.x < 60 || b.x > W - 60) b.moveDir = -b.moveDir;

        int baseRate = b.phase == 2 ? 50 : 80;
        int shootRate = Math.max(20, (int) Math.round(baseRate / (tier.shootMul * roundMul())));
        if (b.moveTick % shootRate == 0) {
            bullets.add(bullet(b.x - 20, b.y + 55, false));
            bullets.add(bullet(b.x, b.y + 55, false));
            bullets.add(bullet(b.x + 20, b.y + 55, false));
        }
        if (b.phase == 2 && b.moveTick % 70 == 0) {
            // 플레이어를 노리는 조준탄
            double dx = player.x - b.x, dy = player.y - (b.y + 55);
            double len = Math.hypot(dx, dy);
            if (len == 0) len = 1;
            bullets.add(bullet(b.x, b.y + 55, false, dx / len * 4.5, dy / len * 4.5));
        }
        if (b.phase == 2 && b.moveTick % 100 == 0) {
            for (int i = -2; i <= 2; i++) bullets.add(bullet(b.x + i * 18, b.y + 55, false));
        }
    }

    /** 폭탄 (화면의 모든 적 / 보스에 피해) */
    public void triggerBomb() {
        if (!bossStage) {
            for (Enemy en : enemies) {
                if (en.active) killEnemy(en);
            }
            pruneEnemies();
        } else if (boss != null) {
            for (int i = 0; i < 3; i++) {
                if (boss == null) break;
                if (damageBoss()) break;
            }
        }
    }

    // ---- 충돌 ----
    void checkCollisions() {
        // 플레이어 총알 vs 적 / 보스
        for (Bullet b : bullets) {
            if (!b.fromPlayer || !b.active) continue;
            if (!bossStage) {
                for (Enemy en : enemies) {
                    if (!en.active || !b.active) continue;
                    if (b.hits != null && b.hits.contains(en)) continue;
                    if (!overlaps(bulletX(b), bulletY(b), 4, 10, en.x - 22, en.y, 44, 44)) continue;
                    if (b.hits != null) b.hits.add(en);
                    else b.active = false;
                    en.hp--;
                    if (en.hp <= 0) killEnemy(en);
                }
                pruneEnemies();
            } else if (boss != null && !bossEntering(boss)) {
                if (b.hits != null && b.hits.contains(boss)) continue;
                if (!overlaps(bulletX(b), bulletY(b), 4, 10, boss.x - 75, boss.y - 50, 150, 100)) continue;
                if (b.hits != null) b.hits.add(boss);
                else b.active = false;
                damageBoss();
            }
        }

        // 적 총알 vs 플레이어
        if (player.inv <= 0) {
            for (Bullet b : bullets) {
                if (b.fromPlayer || !b.active) continue;
                if (overlaps(bulletX(b), bulletY(b), 4, 10, player.x - 30, player.y - 60, 60, 60)) {
                    b.active = false;
                    loseLife();
                    player.inv = 120;
                    if (gameOver) return;
                }
            }
        }

        // 적기와 플레이어 직접 충돌
        for (Enemy en : enemies) {
            if (!en.active || !overlaps(en.x - 22, en.y, 44, 44, player.x - 30, player.y - 60, 60, 60)) continue;
            if (en.diving) {
                en.active = false;
                if (player.inv <= 0) {
                    loseLife();
                    player.inv = 120;
                    if (gameOver) return;
                }
                continue;
            }
            gameOver = true;
            return;
        }
    }

    // ---- 한 틱 ----
    public void tick() {
        if (gameOver) return;

        if (keyLeft) player.x = Math.max(30, player.x - 6);
        if (keyRight) player.x = Math.min(W - 30, player.x + 6);
        if (keyUp) player.y = Math.max(H / 2.0, player.y - 6);
        if (keyDown) player.y = Math.min(H - 10, player.y + 6);
        if (Math.abs(joyX) > 0.2) player.x = clamp(player.x + joyX * 7, 30, W - 30);
        if (Math.abs(joyY) > 0.2) player.y = clamp(player.y + joyY * 7, H / 2.0, H - 10);
        if (player.inv > 0) player.inv--;

        if (fxRapid > 0) fxRapid--;
        if (fxDouble > 0) fxDouble--;
        if (fxPierce > 0) fxPierce--;
        if (fxScore2 > 0) fxScore2--;
        if (fxSlow > 0) fxSlow--;
        scroll = (scroll + 1) % H;
        if (banner > 0) banner--;
        if (comboTimer > 0 && --comboTimer == 0) combo = 0;

        int baseCd = fxRapid > 0 ? 7 : 18;
        double muzzleY = player.y - 30;

        if ((keySpace || autoFire) && shootCd <= 0) {
            if (fxDouble > 0) {
                bullets.add(bullet(player.x - 10, muzzleY, true));
                bullets.add(bullet(player.x + 10, muzzleY, true));
            } else {
                bullets.add(bullet(player.x, muzzleY, true));
            }
            shootCd = baseCd;
        }
        if (shootCd > 0) shootCd--;

        if (keyZ && missileCd <= 0) {
            bullets.add(bullet(player.x, muzzleY, true));
            bullets.add(bullet(player.x - 18, muzzleY, true, -2, -8));
            bullets.add(bullet(player.x + 18, muzzleY, true, 2, -8));
            missileCd = 25;
        }
        if (missileCd > 0) missileCd--;

        if (bombCd > 0) bombCd--;

        for (Item it : items) {
            it.y += 2;
            it.tick++;
            if (it.y > H) it.active = false;
        }
        pruneItems();
        for (Item it : items) {
            if (it.active && overlaps(it.x - 10, it.y - 10, 20, 20, player.x - 30, player.y - 60, 60, 60)) {
                applyItem(it.type);
                it.active = false;
            }
        }

        for (Bullet b : bullets) {
            b.x += b.dx;
            b.y += b.dy;
            if (b.y < 0 || b.y > H || b.x < 0 || b.x > W) b.active = false;
        }
        pruneBullets();

        if (!bossStage) updateEnemies();
        else updateBoss();

        checkCollisions();
        pruneEnemies();

        // 단계 클리어: 3, 6, 9단계는 보스전 (라운드마다 반복)
        if (!bossStage && enemies.isEmpty() && !gameOver) {
            if (stageNo() % 3 == 0) {
                bossStage = true;
                boss = makeBoss();
            } else {
                addScore(50 * level); // 단계 클리어 보너스
                level++;
                enemyDir = 1;
                spawnEnemies();
                beginStage();
            }
        }
    }

    // ---- 유틸 ----
    static double clamp(double v, double lo, double hi) { return Math.max(lo, Math.min(hi, v)); }

    static double bulletX(Bullet b) { return b.x - 2; }

    static double bulletY(Bullet b) { return b.y; }

    static boolean overlaps(double ax, double ay, double aw, double ah,
                            double bx, double by, double bw, double bh) {
        return ax < bx + bw && ax + aw > bx && ay < by + bh && ay + ah > by;
    }

    void pruneEnemies() {
        ArrayList<Enemy> n = new ArrayList<>();
        for (Enemy e : enemies) if (e.active) n.add(e);
        enemies = n;
    }

    void pruneItems() {
        ArrayList<Item> n = new ArrayList<>();
        for (Item i : items) if (i.active) n.add(i);
        items = n;
    }

    void pruneBullets() {
        ArrayList<Bullet> n = new ArrayList<>();
        for (Bullet b : bullets) if (b.active) n.add(b);
        bullets = n;
    }
}
