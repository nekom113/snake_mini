package com.alice.snake;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;

public class MainActivity extends Activity {

    private SnakeView snakeView;
    private Button speedButton;
    private Button resetButton;
    private AlertDialog speedDialog;
    private AlertDialog milestoneDialog;
    /** Activity уходила в onStop: после возврата ждём стрелку, а не продолжаем сразу. */
    private boolean stopped;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final SharedPreferences prefs = getSharedPreferences("snake", Context.MODE_PRIVATE);
        final int savedSpeed = clampSpeed(prefs.getInt("speed", 0));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.rgb(12, 12, 12));

        // Верхняя панель: Остановить + Скорость + Сбросить прогресс (после проигрыша)
        LinearLayout topBar = new LinearLayout(this);
        topBar.setOrientation(LinearLayout.HORIZONTAL);
        topBar.setGravity(Gravity.CENTER);

        Button stopButton = new Button(this);
        stopButton.setText("Остановить");
        stopButton.setTextSize(15f);
        stopButton.setAllCaps(false);
        stopButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                snakeView.pause();
                finish();
            }
        });

        speedButton = new Button(this);
        speedButton.setText("Скорость: " + SnakeView.SPEED_NAMES[savedSpeed]);
        speedButton.setTextSize(14f);
        speedButton.setAllCaps(false);
        speedButton.setSingleLine(false);
        speedButton.setMaxLines(2);
        speedButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSpeedDialog(); }
        });

        resetButton = new Button(this);
        resetButton.setText("Сбросить прогресс");
        resetButton.setTextSize(13f);
        resetButton.setAllCaps(false);
        resetButton.setSingleLine(false);
        resetButton.setMaxLines(2);
        resetButton.setVisibility(View.GONE);
        resetButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                snakeView.resetBest();
                resetButton.setVisibility(View.GONE);
            }
        });

        int edge = dp(6);
        int gap = dp(3);
        int top = dp(8);
        LinearLayout.LayoutParams tb1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tb1.setMargins(edge, top, gap, gap);
        LinearLayout.LayoutParams tb2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tb2.setMargins(gap, top, gap, gap);
        LinearLayout.LayoutParams tb3 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tb3.setMargins(gap, top, edge, gap);
        topBar.addView(stopButton, tb1);
        topBar.addView(speedButton, tb2);
        topBar.addView(resetButton, tb3);
        root.addView(topBar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Игровое поле
        snakeView = new SnakeView(this, prefs);
        snakeView.setMilestoneListener(new SnakeView.MilestoneListener() {
            @Override public void onMilestone(int score) { showMilestoneDialog(score); }
        });
        snakeView.setGameOverListener(new SnakeView.GameOverListener() {
            @Override public void onGameOver() { resetButton.setVisibility(View.VISIBLE); }
        });
        snakeView.setRestartListener(new SnakeView.RestartListener() {
            @Override public void onRestart() { resetButton.setVisibility(View.GONE); }
        });
        root.addView(snakeView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        DpadView dpad = new DpadView(this);
        dpad.setOnDirectionListener(new DpadView.Listener() {
            @Override public void onDirection(int direction) {
                snakeView.setDirection(direction);
            }
        });
        int screenW = getResources().getDisplayMetrics().widthPixels;
        int screenH = getResources().getDisplayMetrics().heightPixels;
        int pad = Math.min(screenW - dp(28), Math.min(dp(300), (int) (screenH * 0.36f)));
        LinearLayout.LayoutParams dpadLp = new LinearLayout.LayoutParams(pad, pad);
        dpadLp.gravity = Gravity.CENTER_HORIZONTAL;
        dpadLp.topMargin = dp(2);
        dpadLp.bottomMargin = dp(8);
        root.addView(dpad, dpadLp);

        setContentView(root);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static int clampSpeed(int idx) {
        if (idx < 0 || idx >= SnakeView.SPEED_NAMES.length) return 0;
        return idx;
    }

    private void resumeIfPlaying() {
        if (!snakeView.isWaitingStart() && !snakeView.isGameOver()) {
            snakeView.resume();
        }
    }

    /** Выбор скорости: игра приостанавливается, после выбора продолжается. */
    private void showSpeedDialog() {
        if (isFinishing()) return;
        if (speedDialog != null && speedDialog.isShowing()) return;
        if (!snakeView.isGameOver() && !snakeView.isWaitingStart()) {
            snakeView.pause();
        }
        final int current = snakeView.getSpeedIndex();
        speedDialog = new AlertDialog.Builder(this)
                .setTitle("Выберите скорость")
                .setSingleChoiceItems(SnakeView.SPEED_NAMES, current,
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                snakeView.setSpeedIndex(which);
                                speedButton.setText("Скорость: " + SnakeView.SPEED_NAMES[which]);
                                resumeIfPlaying();
                                dialog.dismiss();
                            }
                        })
                .setNegativeButton("Отмена", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        resumeIfPlaying();
                    }
                })
                .setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override public void onCancel(DialogInterface dialog) {
                        resumeIfPlaying();
                    }
                })
                .show();
    }

    /** Каждые 20 очков: продолжить или выйти. */
    private void showMilestoneDialog(int score) {
        if (isFinishing()) return;
        if (milestoneDialog != null && milestoneDialog.isShowing()) return;
        milestoneDialog = new AlertDialog.Builder(this)
                .setMessage("Ты достиг хорошего результата — " + score + " очков, отдохнём?")
                .setPositiveButton("Продолжить", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        snakeView.resume();
                    }
                })
                .setNegativeButton("Выйти", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        finish(); // партия уже сохранена
                    }
                })
                .setCancelable(false)
                .show();
    }

    private void dismissDialog(AlertDialog dialog) {
        if (dialog != null && dialog.isShowing()) dialog.dismiss();
    }

    private boolean dialogUp() {
        return (speedDialog != null && speedDialog.isShowing())
                || (milestoneDialog != null && milestoneDialog.isShowing());
    }

    @Override
    protected void onPause() {
        super.onPause();
        snakeView.pause();
    }

    @Override
    protected void onStop() {
        super.onStop();
        stopped = true;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (stopped) {
            stopped = false;
            snakeView.waitForArrow();
            return;
        }
        if (dialogUp()) return;
        if (!snakeView.isWaitingStart() && !snakeView.isGameOver()) {
            snakeView.resume();
        }
    }

    @Override
    protected void onDestroy() {
        dismissDialog(speedDialog);
        dismissDialog(milestoneDialog);
        super.onDestroy();
    }
}
