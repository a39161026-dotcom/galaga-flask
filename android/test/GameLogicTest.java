import com.galaga.GameLogic;

/**
 * 안드로이드 없이 게임 규칙만 확인하는 테스트.
 * 실행: android/test/run-tests.sh
 */
public class GameLogicTest {
    static int failed = 0;

    static void check(boolean ok, String name) {
        System.out.println((ok ? "PASS " : "FAIL ") + name);
        if (!ok) failed++;
    }

    public static void main(String[] args) {
        // 시작 상태
        GameLogic g = new GameLogic(1);
        check(g.enemies.size() == 32, "start: 32 enemies");
        check(g.level == 1 && g.lives == 3, "start: level 1, lives 3");
        check(g.roundNo() == 1 && g.stageNo() == 1, "start: round 1, stage 1");

        // 아이템 효과
        g.applyItem(GameLogic.IT_DOUBLE);
        check(g.fxDouble == 300, "item DOUBLE: 3 seconds");
        g.applyItem(GameLogic.IT_PIERCE);
        check(g.fxPierce == 300, "item PIERCE: 3 seconds");
        g.applyItem(GameLogic.IT_BOMB);
        g.bombCd = 100;
        g.applyItem(GameLogic.IT_BOMB);
        check(g.bombCd == 0, "item BOMB: refills bomb cooldown");
        g.applyItem(GameLogic.IT_SCORE2);
        check(g.fxScore2 == 1000, "item SCORE2: 10 seconds");
        g.score = 0;
        g.addScore(100);
        check(g.score == 200, "SCORE2 doubles points");
        g.applyItem(GameLogic.IT_SLOW);
        check(g.fxSlow == 500, "item SLOW: 5 seconds");
        g.lives = 5;
        g.applyItem(GameLogic.IT_LIFE);
        check(g.lives == 5, "item LIFE: capped at 5");
        g.lives = 2;
        g.applyItem(GameLogic.IT_LIFE);
        check(g.lives == 3, "item LIFE: +1");
        g.applyItem(GameLogic.IT_SHIELD);
        check(g.player.inv == 180, "item SHIELD: 1.8 seconds");

        // 최종 보스(9단계) 처치 → 게임 끝이 아니라 다음 라운드
        g = new GameLogic(2);
        g.level = 9;
        g.killBoss();
        check(g.level == 10 && !g.gameOver, "stage 9 boss -> stage 10, no game over");
        check(g.roundNo() == 2 && g.stageNo() == 1, "stage 10 is round 2, stage 1");

        // 라운드 2 보스 체력: (10 + 12*5) * 보통(1.0) * 1.35 = 94.5 -> 95
        g = new GameLogic(3);
        g.level = 12;
        g.tier = GameLogic.TIERS[1];
        GameLogic.Boss b = g.makeBoss();
        check(b.maxHp == 95, "round 2 boss HP = 95 (보통), got " + b.maxHp);

        // 난이도 3종이 모두 뽑히는지
        g = new GameLogic(4);
        java.util.Set<String> names = new java.util.HashSet<>();
        for (int i = 0; i < 60; i++) {
            g.beginStage();
            names.add(g.tier.name);
        }
        check(names.size() == 3, "random tiers: all 3 appear, got " + names);

        // 긴 시뮬레이션: 자동 발사 + 좌우 이동, 예외 없이 진행되고 단계가 올라가는지
        g = new GameLogic(5);
        g.autoFire = true;
        int maxLevel = 1;
        boolean sawBoss = false;
        try {
            for (int i = 0; i < 60000; i++) {
                g.keyLeft = (i / 150) % 2 == 0;
                g.keyRight = !g.keyLeft;
                g.lives = 99; // 피격으로 끝나지 않게 고정
                g.gameOver = false;
                g.tick();
                if (g.level > maxLevel) maxLevel = g.level;
                if (g.bossStage) sawBoss = true;
            }
            check(true, "simulation 60000 ticks without exception");
        } catch (RuntimeException e) {
            check(false, "simulation threw " + e);
        }
        check(maxLevel >= 3, "simulation reached stage >= 3, got " + maxLevel);
        check(sawBoss, "simulation reached a boss stage");

        // 콤보 배율: 1~3 x1, 4~6 x2, 최대 x5
        g = new GameLogic(6);
        g.enemies.clear();
        g.combo = 0;
        for (int i = 0; i < 4; i++) g.killEnemy(new GameLogic.Enemy(0, 0));
        check(g.combo == 4 && g.comboMul() == 2, "combo: 4 kills -> x2");
        for (int i = 0; i < 40; i++) g.killEnemy(new GameLogic.Enemy(0, 0));
        check(g.comboMul() == 5, "combo: multiplier capped at x5");

        // 돌격 적: 2단계부터 나옴
        g = new GameLogic(7);
        g.level = 2;
        boolean dived = false;
        for (int i = 0; i < 600 && !dived; i++) {
            g.tick();
            for (GameLogic.Enemy e : g.enemies) if (e.diving) dived = true;
        }
        check(dived, "dive enemy appears in stage 2");

        // 탱커 적: 4단계 이후 생성되는 적 중 일부는 체력 2
        g = new GameLogic(8);
        g.level = 4;
        g.enemies.clear();
        g.tick(); // 전멸 상태 → 다음 단계(5) 생성
        int tanks = 0;
        for (GameLogic.Enemy e : g.enemies) if (e.hp > 1) tanks++;
        check(g.level == 5 && tanks > 0, "tanker enemies appear from stage 4 (got " + tanks + ")");

        System.out.println(failed == 0 ? "ALL PASSED" : failed + " FAILED");
        System.exit(failed == 0 ? 0 : 1);
    }
}
