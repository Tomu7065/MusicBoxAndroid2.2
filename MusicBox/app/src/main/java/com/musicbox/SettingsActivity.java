package com.musicbox;

import android.app.Activity;
import android.os.Bundle;
import android.view.View;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;

import com.musicbox.util.Prefs;
import com.musicbox.util.Ui;

public class SettingsActivity extends Activity {

    private static final String[] SOURCE_KEYS =
            {"netease", "kugou", "qq", "kuwo", "migu"};

    private EditText etCookie;
    private Spinner spDefaultSource;
    private String selectedSource;

    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);

        etCookie = (EditText) findViewById(R.id.etCookie);
        etCookie.setText(Prefs.neteaseCookie(this));

        spDefaultSource = (Spinner) findViewById(R.id.spDefaultSource);
        String[] labels = new String[]{
                getString(R.string.source_netease), getString(R.string.source_kugou),
                getString(R.string.source_qq),
                getString(R.string.source_kuwo), getString(R.string.source_migu)};
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(this,
                android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spDefaultSource.setAdapter(adapter);

        selectedSource = Prefs.defaultSource(this);
        spDefaultSource.setSelection(indexOf(selectedSource));
        spDefaultSource.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                selectedSource = SOURCE_KEYS[position];
            }

            public void onNothingSelected(AdapterView<?> parent) {
            }
        });

        findViewById(R.id.btnSave).setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                Prefs.setNeteaseCookie(SettingsActivity.this,
                        etCookie.getText().toString().trim());
                Prefs.setDefaultSource(SettingsActivity.this, selectedSource);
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

    private static int indexOf(String key) {
        for (int i = 0; i < SOURCE_KEYS.length; i++) {
            if (SOURCE_KEYS[i].equals(key)) return i;
        }
        return 0;
    }
}
