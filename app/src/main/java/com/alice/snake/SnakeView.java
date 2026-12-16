package com.alice.snake;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

public class SnakeView extends View {

    public static final int GRID = 15; // поле 15x15 клеток
    public static final int[] SPEED_MS = {1000, 500, 167, 83};
    public static final String[] SPEED_NAMES = {"Скучный", "Начальный", "Весёлый", "Профи"};

    public interface MilestoneListener {
        void onMilestone(int score);
    }

    public interface GameOverListener {
        void onGameOver();
    }

    public interface RestartListener {
        void onRestart();
    }

    public static final int DIR_UP = 0, DIR_DOWN = 1, DIR_LEFT = 2, DIR_RIGHT = 3;
    private static final int MILESTONE = 20;

    private final SharedPreferences prefs;
    private MilestoneListener milestoneListener;
    private GameOverListener gameOverListener;
    private RestartListener restartListener;

    private final Paint snakePaint = new Paint();
    private final Paint headPaint = new Paint();
    private final Paint applePaint = new Paint();
    private final Paint boardPaint = new Paint();
    private final Paint gridPaint = new Paint();
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bestPaint = new Paint(Paint.ANTI_ALIAS_FLAG);

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable stepRunnable = new Runnable() {
        @Override public void run() { step(); }
    };
    private final Random random = new Random();

    private final Deque<int[]> body = new ArrayDeque<int[]>();
    private int dir = DIR_RIGHT;
    private int pendingDir = DIR_RIGHT;
    private int appleRow = -1;
    private int appleCol = -1;
    private int score = 0;
    private int best = 0;
    private int growth = 0; // клетки, которые ещё вырастут на следующих шагах (чит «вниз»)
    private boolean gameOver = false;
    private boolean won = false;
    private boolean paused = false;
    private boolean waitingStart = true; // ждём первую стрелку после входа в игру
    private int speedIdx = 0;
    private int upCount = 0;   // чит: 5 нажатий "вверх" подряд
    private int downCount = 0; // чит: 10 нажатий "вниз" подряд

    private int cellSize;
    private int boardLeft;
    private int boardTop;

    public SnakeView(Context context, SharedPreferences prefs) {
        super(context);
        this.prefs = prefs;
        snakePaint.setColor(Color.rgb(76, 175, 80));
        headPaint.setColor(Color.rgb(139, 195, 74));
        applePaint.setColor(Color.rgb(229, 57, 53));
        boardPaint.setColor(Color.rgb(22, 26, 22));
        gridPaint.setColor(Color.rgb(40, 48, 40));
        gridPaint.setStyle(Paint.Style.STROKE);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        bestPaint.setColor(Color.rgb(76, 175, 80));
        bestPaint.setTextAlign(Paint.Align.CENTER);
        best = Math.max(0, prefs.getInt("best", 0));
        int storedSpeed = prefs.getInt("speed", 0);
        speedIdx = clampSpeed(storedSpeed);
        if (speedIdx != storedSpeed) {
            prefs.edit().putInt("speed", speedIdx).apply();
        }
        restoreOrStart();
    }

    public void setMilestoneListener(MilestoneListener l) {
        milestoneListener = l;
    }

    public void setGameOverListener(GameOverListener l) {
        gameOverListener = l;
    }

    public void setRestartListener(RestartListener l) {
        restartListener = l;
    }

    /** Загрузка сохранённой партии или новая игра; до первой стрелки змейка стоит. */
    private void restoreOrStart() {
        String bodyStr = prefs.getString("body", null);
        boolean restored = false;
        if (bodyStr != null && bodyStr.length() > 0) {
            try {
                restored = restore(bodyStr,
                        prefs.getInt("dir", DIR_RIGHT),
                        prefs.getInt("pendingDir", prefs.getInt("dir", DIR_RIGHT)),
                        prefs.getInt("appleRow", -1),
                        prefs.getInt("appleCol", -1),
                        prefs.getInt("score", 0),
                        prefs.getInt("growth", 0));
            } catch (RuntimeException ignored) {
                restored = false;
            }
        }
        if (!restored) {
            clearSavedGame();
            resetGame();
        }
        paused = true;
        waitingStart = true;
        pendingDir = dir;
        invalidate();
    }

    private void resetGame() {
        body.clear();
        int r = GRID / 2;
        body.addLast(new int[]{r, r + 1}); // голова
        body.addLast(new int[]{r, r});
        body.addLast(new int[]{r, r - 1});
        dir = DIR_RIGHT;
        pendingDir = DIR_RIGHT;
        score = 0;
        growth = 0;
        gameOver = false;
        won = false;
        paused = false;
        upCount = 0;
        downCount = 0;
        placeApple();
    }

    private boolean restore(String bodyStr, int savedDir, int savedPending,
                            int aRow, int aCol, int savedScore, int savedGrowth) {
        Deque<int[]> loaded = new ArrayDeque<int[]>();
        boolean[][] taken = new boolean[GRID][GRID];
        String[] parts = bodyStr.split(";");
        for (String part : parts) {
            if (part.length() == 0) return false;
            String[] rc = part.split(",");
            if (rc.length != 2) return false;
            int r = Integer.parseInt(rc[0]);
            int c = Integer.parseInt(rc[1]);
            if (r < 0 || c < 0 || r >= GRID || c >= GRID || taken[r][c]) return false;
            taken[r][c] = true;
            loaded.addLast(new int[]{r, c});
        }
        if (loaded.isEmpty() || savedDir < DIR_UP || savedDir > DIR_RIGHT) return false;

        body.clear();
        body.addAll(loaded);
        dir = savedDir;
        pendingDir = (savedPending < DIR_UP || savedPending > DIR_RIGHT || isOpposite(savedDir, savedPending))
                ? savedDir : savedPending;
        score = Math.max(0, savedScore);
        growth = Math.max(0, Math.min(savedGrowth, GRID * GRID));
        gameOver = false;
        won = false;
        paused = false;
        if (aRow < 0 || aCol < 0 || aRow >= GRID || aCol >= GRID || taken[aRow][aCol]) {
            if (!placeApple()) {
                won = true;
                gameOver = true;
            }
        } else {
            appleRow = aRow;
            appleCol = aCol;
        }
        return true;
    }

    /** @return false, если свободной клетки нет — поле заполнено */
    private boolean placeApple() {
        int cells = GRID * GRID;
        if (body.size() >= cells) {
            appleRow = -1;
            appleCol = -1;
            return false;
        }
        int free = cells - body.size();
        for (int attempt = 0; attempt < free * 3 + 1; attempt++) {
            int r = random.nextInt(GRID);
            int c = random.nextInt(GRID);
            if (!occupies(r, c)) {
                appleRow = r;
                appleCol = c;
                return true;
            }
        }
        for (int r = 0; r < GRID; r++) {
            for (int c = 0; c < GRID; c++) {
                if (!occupies(r, c)) {
                    appleRow = r;
                    appleCol = c;
                    return true;
                }
            }
        }
        appleRow = -1;
        appleCol = -1;
        return false;
    }

    private boolean occupies(int r, int c) {
        for (int[] seg : body) {
            if (seg[0] == r && seg[1] == c) return true;
        }
        return false;
    }

    private void startTimer() {
        handler.removeCallbacks(stepRunnable);
        handler.postDelayed(stepRunnable, SPEED_MS[speedIdx]);
    }

    private static int clampSpeed(int idx) {
        int n = Math.min(SPEED_MS.length, SPEED_NAMES.length);
        if (idx < 0 || idx >= n) return 0;
        return idx;
    }

    public void setSpeedIndex(int idx) {
        speedIdx = clampSpeed(idx);
        prefs.edit().putInt("speed", speedIdx).apply();
        if (!paused && !waitingStart && !gameOver) startTimer();
    }

    public int getSpeedIndex() {
        return speedIdx;
    }

    public boolean isWaitingStart() {
        return waitingStart;
    }

    public boolean isGameOver() {
        return gameOver;
    }

    /** Остановка: кнопка «Остановить», диалог или уход приложения в фон. */
    public void pause() {
        paused = true;
        handler.removeCallbacks(stepRunnable);
        saveState();
    }

    /** Продолжение игры. Сбрасывает ожидание стрелки. */
    public void resume() {
        if (gameOver) return;
        paused = false;
        waitingStart = false;
        startTimer();
        invalidate();
    }

    /** Вход в игру и возврат из фона: змейка стоит, пока не нажата стрелка. */
    public void waitForArrow() {
        if (gameOver) return;
        paused = true;
        waitingStart = true;
        pendingDir = dir;
        handler.removeCallbacks(stepRunnable);
        invalidate();
    }

    /** Сброс лучшего результата до 0. */
    public void resetBest() {
        best = 0;
        prefs.edit().putInt("best", 0).apply();
        invalidate();
    }

    private void updateBest() {
        if (score > best) {
            best = score;
            prefs.edit().putInt("best", best).apply();
        }
    }

    private void clearSavedGame() {
        prefs.edit()
                .remove("body").remove("dir").remove("pendingDir")
                .remove("appleRow").remove("appleCol")
                .remove("score").remove("growth")
                .apply();
    }

    /** Сохранение состояния: при проигрыше сохранённая партия сбрасывается. */
    public void saveState() {
        SharedPreferences.Editor e = prefs.edit();
        if (gameOver) {
            e.remove("body").remove("dir").remove("pendingDir")
                    .remove("appleRow").remove("appleCol")
                    .remove("score").remove("growth");
        } else {
            StringBuilder sb = new StringBuilder();
            for (int[] seg : body) {
                if (sb.length() > 0) sb.append(";");
                sb.append(seg[0]).append(",").append(seg[1]);
            }
            e.putString("body", sb.toString());
            e.putInt("dir", dir);
            e.putInt("pendingDir", pendingDir);
            e.putInt("appleRow", appleRow);
            e.putInt("appleCol", appleCol);
            e.putInt("score", score);
            e.putInt("growth", growth);
        }
        e.apply();
    }

    private static boolean isOpposite(int a, int b) {
        return (a == DIR_UP && b == DIR_DOWN) || (a == DIR_DOWN && b == DIR_UP)
                || (a == DIR_LEFT && b == DIR_RIGHT) || (a == DIR_RIGHT && b == DIR_LEFT);
    }

    /** Смена направления по кнопке + чит-коды. */
    public void setDirection(int d) {
        if (d < DIR_UP || d > DIR_RIGHT) return;

        if (gameOver) {
            resetGame();
            waitingStart = true;
            paused = true;
            upCount = 0;
            downCount = 0;
            handler.removeCallbacks(stepRunnable);
            if (restartListener != null) restartListener.onRestart();
            invalidate();
            return;
        }

        if (d == DIR_UP) { upCount++; downCount = 0; }
        else if (d == DIR_DOWN) { downCount++; upCount = 0; }
        else { upCount = 0; downCount = 0; }

        boolean cheat = false;
        // Чит: 5 нажатий "вверх" подряд -> +500 очков, длина не меняется
        if (upCount >= 5) {
            upCount = 0;
            score += 500;
            updateBest();
            cheat = true;
        }
        // Чит: 10 нажатий "вниз" подряд -> змейка вырастает на 10 клеток по ходу движения
        if (downCount >= 10) {
            downCount = 0;
            growth = Math.min(GRID * GRID, growth + 10);
            cheat = true;
        }

        if (waitingStart) {
            // Обратная стрелка не стартует партию: иначе змейка сразу входит в себя.
            if (isOpposite(dir, d)) {
                if (cheat) saveState();
                invalidate();
                return;
            }
            dir = d;
            pendingDir = d;
            waitingStart = false;
            paused = false;
            startTimer();
        } else if (!isOpposite(dir, d)) {
            pendingDir = d;
        }
        if (cheat) saveState();
        invalidate();
    }

    private void endGame(boolean filledBoard) {
        gameOver = true;
        won = filledBoard;
        handler.removeCallbacks(stepRunnable);
        saveState();
        if (gameOverListener != null) gameOverListener.onGameOver();
        invalidate();
    }

    private void step() {
        if (paused || gameOver || waitingStart) return;
        handler.postDelayed(stepRunnable, SPEED_MS[speedIdx]);

        int[] head = body.peekFirst();
        if (head == null) {
            handler.removeCallbacks(stepRunnable);
            return;
        }

        dir = pendingDir;
        int nr = head[0];
        int nc = head[1];
        if (dir == DIR_UP) nr--;
        else if (dir == DIR_DOWN) nr++;
        else if (dir == DIR_LEFT) nc--;
        else nc++;

        // стены не препятствие: выходим с одной стороны — появляемся с противоположной
        nr = ((nr % GRID) + GRID) % GRID;
        nc = ((nc % GRID) + GRID) % GRID;

        boolean ate = (nr == appleRow && nc == appleCol);
        boolean tailVacates = !ate && growth == 0;
        int[] tail = body.peekLast();
        if (tail != null && !(tailVacates && tail[0] == nr && tail[1] == nc)) {
            for (int[] seg : body) {
                if (seg[0] == nr && seg[1] == nc) {
                    endGame(false);
                    return;
                }
            }
        }

        body.addFirst(new int[]{nr, nc});
        if (ate) {
            score++;
            updateBest();
            // Хвост в этом шаге не снимается: длина уже +1. growth здесь не увеличиваем.
            if (!placeApple()) {
                endGame(true);
                return;
            }
            if (score % MILESTONE == 0) {
                pause();
                if (milestoneListener != null) milestoneListener.onMilestone(score);
            }
        } else if (growth > 0) {
            growth--;
        } else {
            body.removeLast();
        }
        invalidate();
    }

    private void drawFittedText(Canvas canvas, String text, float cx, float baseline,
                                float desiredSize, float maxWidth, Paint paint) {
        paint.setTextSize(desiredSize);
        float measured = paint.measureText(text);
        if (measured > maxWidth && measured > 0f) {
            paint.setTextSize(desiredSize * maxWidth / measured);
        }
        canvas.drawText(text, cx, baseline, paint);
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        int topSpace = h / 6; // место для счёта и лучшего результата
        int side = Math.min(w, h - topSpace);
        cellSize = Math.max(1, side / GRID);
        int boardSize = cellSize * GRID;
        boardLeft = (w - boardSize) / 2;
        boardTop = topSpace + (h - topSpace - boardSize) / 2;

        canvas.drawColor(Color.rgb(12, 12, 12));

        RectF board = new RectF(boardLeft, boardTop, boardLeft + boardSize, boardTop + boardSize);
        canvas.drawRoundRect(board, 12, 12, boardPaint);

        for (int i = 0; i <= GRID; i++) {
            float x = boardLeft + i * cellSize;
            canvas.drawLine(x, boardTop, x, board.bottom, gridPaint);
            float y = boardTop + i * cellSize;
            canvas.drawLine(boardLeft, y, board.right, y, gridPaint);
        }

        if (appleRow >= 0) {
            float cx = boardLeft + (appleCol + 0.5f) * cellSize;
            float cy = boardTop + (appleRow + 0.5f) * cellSize;
            canvas.drawCircle(cx, cy, cellSize * 0.38f, applePaint);
        }

        boolean head = true;
        for (int[] seg : body) {
            float l = boardLeft + seg[1] * cellSize + 1.5f;
            float t = boardTop + seg[0] * cellSize + 1.5f;
            RectF cell = new RectF(l, t, l + cellSize - 3, t + cellSize - 3);
            canvas.drawRoundRect(cell, cellSize * 0.25f, cellSize * 0.25f,
                    head ? headPaint : snakePaint);
            head = false;
        }

        float cx = w / 2f;
        float textWidth = Math.max(1, boardSize - cellSize);
        drawFittedText(canvas, "Счёт: " + score, cx, boardTop - cellSize * 1.45f,
                cellSize * 0.85f, textWidth, textPaint);
        drawFittedText(canvas, "Лучший результат: " + best, cx, boardTop - cellSize * 0.45f,
                cellSize * 0.62f, textWidth, bestPaint);

        float midY = boardTop + boardSize / 2f;
        if (waitingStart && !gameOver) {
            drawFittedText(canvas, "Кликни на любую стрелку", cx, midY,
                    cellSize * 0.9f, textWidth, textPaint);
        }

        if (gameOver) {
            drawFittedText(canvas, won ? "Поле заполнено" : "Игра окончена",
                    cx, midY - cellSize, cellSize * 1.1f, textWidth, textPaint);
            drawFittedText(canvas, "Нажмите любую стрелку, чтобы начать заново",
                    cx, midY + cellSize, cellSize * 0.7f, textWidth, textPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(stepRunnable);
    }
}
