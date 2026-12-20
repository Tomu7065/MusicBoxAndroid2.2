package com.musicbox;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.EditText;

import com.musicbox.util.Prefs;
import com.musicbox.util.Ui;

public class SettingsActivity extends Activity {

    private EditText etCookie;

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        etCookie = (EditText) findViewById(R.id.etCookie);
        etCookie.setText(Prefs.neteaseCookie(this));

        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setNeteaseCookie(SettingsActivity.this,
                        etCookie.getText().toString().trim());
                Ui.toast(SettingsActivity.this, "已保存");
                finish();
            }
        });

        findViewById(R.id.btnReset).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                etCookie.setText("");
                Prefs.setNeteaseCookie(SettingsActivity.this, "");
                Ui.toast(SettingsActivity.this, "已清除");
            }
        });
    }
}
