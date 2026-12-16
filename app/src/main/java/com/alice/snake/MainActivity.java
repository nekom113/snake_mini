package com.alice.snake;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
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

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        final SharedPreferences prefs = getSharedPreferences("snake", Context.MODE_PRIVATE);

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
        stopButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                snakeView.saveState();
                snakeView.pause();
                finish();
            }
        });

        speedButton = new Button(this);
        speedButton.setText("Скорость: " + SnakeView.SPEED_NAMES[prefs.getInt("speed", 0)]);
        speedButton.setTextSize(15f);
        speedButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showSpeedDialog(); }
        });

        resetButton = new Button(this);
        resetButton.setText("Сбросить прогресс");
        resetButton.setTextSize(13f);
        resetButton.setVisibility(View.GONE);
        resetButton.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                snakeView.resetBest();
                resetButton.setVisibility(View.GONE);
            }
        });

        LinearLayout.LayoutParams tb1 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tb1.setMargins(6, 8, 3, 4);
        LinearLayout.LayoutParams tb2 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tb2.setMargins(3, 8, 3, 4);
        LinearLayout.LayoutParams tb3 = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        tb3.setMargins(3, 8, 6, 4);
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
        root.addView(snakeView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        // Управление: крупные кнопки
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setGravity(Gravity.CENTER);
        controls.setPadding(0, 8, 0, 16);
        controls.setBackgroundColor(Color.rgb(12, 12, 12));

        controls.addView(arrowRow(new String[]{"▲"}, new int[]{SnakeView.DIR_UP}));
        controls.addView(arrowRow(new String[]{"◀", "▼", "▶"},
                new int[]{SnakeView.DIR_LEFT, SnakeView.DIR_DOWN, SnakeView.DIR_RIGHT}));

        root.addView(controls, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        setContentView(root);
    }

    private LinearLayout arrowRow(String[] labels, final int[] dirs) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER);
        for (int i = 0; i < labels.length; i++) {
            final int dir = dirs[i];
            Button b = new Button(this);
            b.setText(labels[i]);
            b.setTextSize(44f);
            b.setTypeface(null, Typeface.BOLD);
            b.setAllCaps(false);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { snakeView.setDirection(dir); }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, 300, 1f);
            p.setMargins(8, 10, 8, 10);
            row.addView(b, p);
        }
        return row;
    }

    /** Выбор скорости: игра приостанавливается, после выбора продолжается. */
    private void showSpeedDialog() {
        if (!snakeView.isGameOver() && !snakeView.isWaitingStart()) {
            snakeView.pause();
        }
        final int current = snakeView.getSpeedIndex();
        new AlertDialog.Builder(this)
                .setTitle("Выберите скорость")
                .setSingleChoiceItems(SnakeView.SPEED_NAMES, current,
                        new DialogInterface.OnClickListener() {
                            @Override public void onClick(DialogInterface dialog, int which) {
                                snakeView.setSpeedIndex(which);
                                speedButton.setText("Скорость: " + SnakeView.SPEED_NAMES[which]);
                                // после выбора игра продолжается (если уже стартовала)
                                if (!snakeView.isWaitingStart() && !snakeView.isGameOver()) {
                                    snakeView.resume();
                                }
                                dialog.dismiss();
                            }
                        })
                .setNegativeButton("Отмена", new DialogInterface.OnClickListener() {
                    @Override public void onClick(DialogInterface dialog, int which) {
                        if (!snakeView.isWaitingStart() && !snakeView.isGameOver()) {
                            snakeView.resume();
                        }
                    }
                })
                .show();
    }

    /** Каждые 20 очков: продолжить или выйти. */
    private void showMilestoneDialog(int score) {
        new AlertDialog.Builder(this)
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

    @Override
    protected void onPause() {
        super.onPause();
        snakeView.saveState();
    }
}
