package com.musicbox.ui;

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.TextView;

import com.musicbox.R;
import com.musicbox.model.Song;
import com.musicbox.util.Ui;

import java.util.List;

public class SongAdapter extends BaseAdapter {

    private final Context context;
    private final List<Song> data;

    public SongAdapter(Context context, List<Song> data) {
        this.context = context;
        this.data = data;
    }

    public int getCount() {
        return data.size();
    }

    public Object getItem(int position) {
        return data.get(position);
    }

    public long getItemId(int position) {
        return position;
    }

    public View getView(int position, View convertView, ViewGroup parent) {
        ViewHolder holder;
        if (convertView == null) {
            LayoutInflater inflater = (LayoutInflater) context
                    .getSystemService(Context.LAYOUT_INFLATER_SERVICE);
            convertView = inflater.inflate(R.layout.item_song, parent, false);
            holder = new ViewHolder();
            holder.title = (TextView) convertView.findViewById(R.id.tvTitle);
            holder.sub = (TextView) convertView.findViewById(R.id.tvSub);
            holder.source = (TextView) convertView.findViewById(R.id.tvSource);
            holder.duration = (TextView) convertView.findViewById(R.id.tvDuration);
            convertView.setTag(holder);
        } else {
            holder = (ViewHolder) convertView.getTag();
        }

        Song song = data.get(position);
        holder.title.setText(song.title);
        holder.sub.setText(song.subtitle());
        holder.source.setText(song.sourceName);
        holder.duration.setText(song.durationMs > 0 ? Ui.time(song.durationMs) : "");
        return convertView;
    }

    private static class ViewHolder {
        TextView title;
        TextView sub;
        TextView source;
        TextView duration;
    }
}
