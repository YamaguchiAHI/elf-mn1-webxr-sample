package com.ahi.webeye;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Bookmarks, kept in the app's own SharedPreferences (newest first). */
final class Bookmarks {
    static final class Item {
        final String title, url;

        Item(String title, String url) {
            this.title = title;
            this.url = url;
        }
    }

    private final SharedPreferences prefs;

    Bookmarks(Context context) {
        prefs = context.getSharedPreferences("mn1_browser_bookmarks", Context.MODE_PRIVATE);
    }

    List<Item> list() {
        List<Item> out = new ArrayList<>();
        try {
            JSONArray a = new JSONArray(prefs.getString("items", "[]"));
            for (int i = 0; i < a.length(); i++) {
                JSONObject o = a.getJSONObject(i);
                out.add(new Item(o.optString("title"), o.optString("url")));
            }
        } catch (JSONException e) {
            // a broken list is started again
        }
        return out;
    }

    boolean contains(String url) {
        if (url == null) return false;
        for (Item i : list()) if (i.url.equals(url)) return true;
        return false;
    }

    void add(String title, String url) {
        List<Item> items = list();
        for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).url.equals(url)) items.remove(i);
        items.add(0, new Item(title == null || title.trim().isEmpty() ? UrlPolicy.displayHost(url) : title.trim(), url));
        save(items);
    }

    void remove(String url) {
        List<Item> items = list();
        for (int i = items.size() - 1; i >= 0; i--) if (items.get(i).url.equals(url)) items.remove(i);
        save(items);
    }

    String json() {
        return prefs.getString("items", "[]");
    }

    private void save(List<Item> items) {
        JSONArray a = new JSONArray();
        try {
            for (Item i : items) a.put(new JSONObject().put("title", i.title).put("url", i.url));
        } catch (JSONException e) {
            return;
        }
        prefs.edit().putString("items", a.toString()).apply();
    }
}
