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

    public static final int DIR_UP = 0, DIR_DOWN = 1, DIR_LEFT = 2, DIR_RIGHT = 3;
    private static final int MILESTONE = 20;

    private final SharedPreferences prefs;
    private MilestoneListener milestoneListener;
    private GameOverListener gameOverListener;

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
    private int growth = 0; // сколько клеток ещё должно вырасти
    private boolean gameOver = false;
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
        best = prefs.getInt("best", 0);
        speedIdx = prefs.getInt("speed", 0);
        restoreOrStart();
    }

    public void setMilestoneListener(MilestoneListener l) {
        milestoneListener = l;
    }

    public void setGameOverListener(GameOverListener l) {
        gameOverListener = l;
    }

    /** Загрузка сохранённой партии или новая игра; до первой стрелки змейка стоит. */
    private void restoreOrStart() {
        String bodyStr = prefs.getString("body", null);
        if (bodyStr != null && bodyStr.length() > 0) {
            int savedDir = prefs.getInt("dir", DIR_RIGHT);
            restore(bodyStr, savedDir,
                    prefs.getInt("appleRow", -1), prefs.getInt("appleCol", -1),
                    prefs.getInt("score", 0));
        } else {
            resetGame();
        }
        paused = true;
        waitingStart = true;
        startTimer();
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
        paused = false;
        placeApple();
    }

    private void restore(String bodyStr, int dir, int appleRow, int appleCol, int score) {
        body.clear();
        String[] parts = bodyStr.split(";");
        for (String part : parts) {
            String[] rc = part.split(",");
            body.addLast(new int[]{Integer.parseInt(rc[0]), Integer.parseInt(rc[1])});
        }
        this.dir = dir;
        this.pendingDir = dir;
        this.appleRow = appleRow;
        this.appleCol = appleCol;
        this.score = score;
        if (this.appleRow < 0) placeApple();
        gameOver = false;
        paused = false;
    }

    private void placeApple() {
        while (true) {
            int r = random.nextInt(GRID);
            int c = random.nextInt(GRID);
            boolean occupied = false;
            for (int[] seg : body) {
                if (seg[0] == r && seg[1] == c) { occupied = true; break; }
            }
            if (!occupied) { appleRow = r; appleCol = c; return; }
        }
    }

    private void startTimer() {
        handler.removeCallbacks(stepRunnable);
        handler.postDelayed(stepRunnable, SPEED_MS[speedIdx]);
    }

    public void setSpeedIndex(int idx) {
        speedIdx = idx;
        prefs.edit().putInt("speed", idx).apply();
        startTimer();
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

    /** Остановка (кнопка "Остановить" или сворачивание игры). */
    public void pause() {
        paused = true;
        saveState();
    }

    /** Продолжение игры. */
    public void resume() {
        paused = false;
        startTimer();
        invalidate();
    }

    /** Сброс лучшего результата до 0. */
    public void resetBest() {
        best = 0;
        prefs.edit().putInt("best", 0).apply();
        invalidate();
    }

    /** Сохранение состояния: при проигрыше сохранённая партия сбрасывается. */
    public void saveState() {
        SharedPreferences.Editor e = prefs.edit();
        if (gameOver) {
            e.remove("body").remove("dir").remove("appleRow").remove("appleCol").remove("score");
        } else {
            StringBuilder sb = new StringBuilder();
            for (int[] seg : body) {
                if (sb.length() > 0) sb.append(";");
                sb.append(seg[0]).append(",").append(seg[1]);
            }
            e.putString("body", sb.toString());
            e.putInt("dir", dir);
            e.putInt("appleRow", appleRow);
            e.putInt("appleCol", appleCol);
            e.putInt("score", score);
        }
        e.apply();
    }

    /** Смена направления по кнопке + чит-коды. */
    public void setDirection(int d) {
        // счётчики подряд идущих нажатий
        if (d == DIR_UP) { upCount++; downCount = 0; }
        else if (d == DIR_DOWN) { downCount++; upCount = 0; }
        else { upCount = 0; downCount = 0; }

        if (gameOver) {
            resetGame();
            waitingStart = true;
            paused = true;
            startTimer();
            invalidate();
            return;
        }

        // Чит: 5 нажатий "вверх" подряд -> +500 очков, длина не меняется
        if (upCount >= 5) {
            upCount = 0;
            score += 500;
            if (score > best) {
                best = score;
                prefs.edit().putInt("best", best).apply();
            }
            saveState();
        }
        // Чит: 10 нажатий "вниз" подряд -> змейка вырастает на 10 клеток
        if (downCount >= 10) {
            downCount = 0;
            growth += 10;
            saveState();
        }

        if (waitingStart) {
            // первый ход после входа — в сторону нажатой стрелки
            dir = d;
            pendingDir = d;
            waitingStart = false;
            paused = false;
            startTimer();
        } else {
            boolean reverse =
                    (dir == DIR_UP && d == DIR_DOWN) || (dir == DIR_DOWN && d == DIR_UP)
                 || (dir == DIR_LEFT && d == DIR_RIGHT) || (dir == DIR_RIGHT && d == DIR_LEFT);
            if (!reverse) pendingDir = d;
        }
        invalidate();
    }

    private void step() {
        if (paused || gameOver || waitingStart) return;
        handler.postDelayed(stepRunnable, SPEED_MS[speedIdx]);

        dir = pendingDir;
        int nr = body.peekFirst()[0];
        int nc = body.peekFirst()[1];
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
        if (!(tailVacates && tail[0] == nr && tail[1] == nc)) {
            for (int[] seg : body) {
                if (seg[0] == nr && seg[1] == nc) {
                    gameOver = true;
                    saveState();
                    if (gameOverListener != null) gameOverListener.onGameOver();
                    invalidate();
                    return;
                }
            }
        }

        body.addFirst(new int[]{nr, nc});
        if (ate) {
            score++;
            if (score > best) {
                best = score;
                prefs.edit().putInt("best", best).apply();
            }
            growth++;
            placeApple();
            if (score % MILESTONE == 0) {
                paused = true;
                saveState();
                if (milestoneListener != null) milestoneListener.onMilestone(score);
            }
        } else if (growth > 0) {
            growth--;
        } else {
            body.removeLast();
        }
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth();
        int h = getHeight();
        int controlSpace = h / 8;
        int topSpace = h / 6; // место для счёта и лучшего результата
        int side = Math.min(w, h - controlSpace - topSpace);
        cellSize = Math.max(1, side / GRID);
        boardLeft = (w - cellSize * GRID) / 2;
        boardTop = topSpace + (h - controlSpace - topSpace - cellSize * GRID) / 2;

        canvas.drawColor(Color.rgb(12, 12, 12));

        RectF board = new RectF(boardLeft, boardTop,
                boardLeft + cellSize * GRID, boardTop + cellSize * GRID);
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

        textPaint.setTextSize(cellSize * 0.85f);
        canvas.drawText("Счёт: " + score, w / 2f, boardTop - cellSize * 1.8f, textPaint);
        bestPaint.setTextSize(cellSize * 0.7f);
        canvas.drawText("Лучший результат: " + best, w / 2f, boardTop - cellSize * 0.85f, bestPaint);

        if (waitingStart && !gameOver) {
            textPaint.setTextSize(cellSize * 0.9f);
            canvas.drawText("Кликни на любую стрелку",
                    w / 2f, boardTop + side / 2f, textPaint);
        }

        if (gameOver) {
            textPaint.setTextSize(cellSize * 1.1f);
            canvas.drawText("Игра окончена", w / 2f, boardTop + side / 2f - cellSize, textPaint);
            textPaint.setTextSize(cellSize * 0.7f);
            canvas.drawText("Нажмите любую стрелку, чтобы начать заново",
                    w / 2f, boardTop + side / 2f + cellSize, textPaint);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        handler.removeCallbacks(stepRunnable);
    }
}
