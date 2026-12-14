package com.qodercn.multispace;

import android.app.Activity;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.util.LruCache;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.Filter;
import android.widget.Filterable;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class AppPickerActivity extends Activity {
    static final String EXTRA_PACKAGE = "package";
    static final String EXTRA_LABEL = "label";

    private final List<AppItem> allApps = new ArrayList<>();
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final LruCache<String, Drawable> iconCache = new LruCache<String, Drawable>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String packageName, Drawable drawable) {
            int width = Math.max(1, drawable.getIntrinsicWidth());
            int height = Math.max(1, drawable.getIntrinsicHeight());
            return width * height * 4;
        }
    };
    private AppAdapter adapter;
    private EditText search;
    private TextView count;
    private ListView list;
    private boolean destroyed;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(new WatermarkDrawable(this));
        Ui.safeInsets(root, 20, 12);

        LinearLayout titleRow = new LinearLayout(this);
        titleRow.setOrientation(LinearLayout.HORIZONTAL);
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.Button back = Ui.button(this, "返回", false, false);
        back.setMinHeight(Ui.dp(this, 48));
        back.setOnClickListener(v -> finish());
        titleRow.addView(back);
        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
        titleParams.leftMargin = Ui.dp(this, 16);
        titleBox.setLayoutParams(titleParams);
        titleBox.addView(text("选择应用", 22, R.color.text, true));
        count = text("正在加载应用…", 12, R.color.muted, false);
        titleBox.addView(count);
        titleRow.addView(titleBox);
        root.addView(titleRow);

        search = new EditText(this);
        search.setHint("搜索应用名称或包名");
        search.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        search.setTextColor(Ui.color(this, R.color.text));
        search.setHintTextColor(Ui.color(this, R.color.muted));
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setInputType(android.text.InputType.TYPE_CLASS_TEXT);
        search.setMinHeight(Ui.dp(this, 52));
        int padding = Ui.dp(this, 14);
        search.setPadding(padding, 0, padding, 0);
        android.graphics.drawable.GradientDrawable searchBackground = new android.graphics.drawable.GradientDrawable();
        searchBackground.setColor(Ui.color(this, R.color.surface));
        searchBackground.setCornerRadius(Ui.dp(this, 14));
        searchBackground.setStroke(Ui.dp(this, 1), Ui.color(this, R.color.border));
        search.setBackground(searchBackground);
        search.setOnFocusChangeListener((view, focused) -> {
            searchBackground.setStroke(Ui.dp(this, focused ? 2 : 1),
                    Ui.color(this, focused ? R.color.accent : R.color.border));
            search.invalidate();
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                adapter.getFilter().filter(s);
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        search.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event != null && event.getKeyCode() == KeyEvent.KEYCODE_ENTER)) {
                list.setSelection(0);
                return true;
            }
            return false;
        });
        LinearLayout.LayoutParams searchParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, Ui.dp(this, 52));
        searchParams.topMargin = Ui.dp(this, 12);
        searchParams.bottomMargin = Ui.dp(this, 12);
        root.addView(search, searchParams);

        list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(Ui.color(this, R.color.border)));
        list.setDividerHeight(Ui.dp(this, 1));
        list.setCacheColorHint(android.graphics.Color.TRANSPARENT);
        adapter = new AppAdapter();
        list.setAdapter(adapter);
        list.setOnItemClickListener((parent, view, position, id) -> {
            AppItem item = adapter.getItem(position);
            if (item == null) return;
            Intent result = new Intent();
            result.putExtra(EXTRA_PACKAGE, item.info.packageName);
            result.putExtra(EXTRA_LABEL, item.label);
            setResult(RESULT_OK, result);
            finish();
        });
        LinearLayout.LayoutParams listParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1);
        root.addView(list, listParams);

        TextView hint = text("仅列出具有桌面启动入口的应用。系统应用也可选择，但兼容性风险更高。", 12, R.color.muted, false);
        hint.setPadding(0, Ui.dp(this, 10), 0, Ui.dp(this, 6));
        root.addView(hint);
        setContentView(root);
        executor.execute(this::loadApps);
    }

    private void loadApps() {
        try {
            PackageManager pm = getPackageManager();
            Intent launcherIntent = new Intent(Intent.ACTION_MAIN);
            launcherIntent.addCategory(Intent.CATEGORY_LAUNCHER);
            Set<String> launchable = new HashSet<>();
            for (ResolveInfo info : pm.queryIntentActivities(launcherIntent, 0)) {
                if (info.activityInfo != null) launchable.add(info.activityInfo.packageName);
            }
            Map<String, Integer> existing = new HashMap<>();
            for (CloneInventory.Discovered item : CloneInventory.discoverShallow(this)) {
                Integer value = existing.get(item.sourcePackage);
                existing.put(item.sourcePackage, value == null ? 1 : value + 1);
            }
            List<AppItem> loaded = new ArrayList<>();
            for (ApplicationInfo info : pm.getInstalledApplications(0)) {
                if (getPackageName().equals(info.packageName) || !launchable.contains(info.packageName)) continue;
                CharSequence label = pm.getApplicationLabel(info);
                loaded.add(new AppItem(info, label == null ? info.packageName : label.toString(),
                        existing.getOrDefault(info.packageName, 0)));
            }
            Collections.sort(loaded, (a, b) ->
                    Collator.getInstance(Locale.CHINA).compare(a.label, b.label));
            runOnUiThread(() -> {
                if (destroyed) return;
                allApps.clear();
                allApps.addAll(loaded);
                adapter.shown = new ArrayList<>(allApps);
                count.setText(getString(R.string.app_count_format, allApps.size()));
                adapter.notifyDataSetChanged();
            });
        } catch (RuntimeException error) {
            runOnUiThread(() -> {
                if (destroyed) return;
                count.setText("应用加载失败，请返回后重试");
            });
        }
    }

    private TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, size);
        view.setTextColor(Ui.color(this, color));
        if (bold) view.setTypeface(view.getTypeface(), Typeface.BOLD);
        return view;
    }

    private static final class AppItem {
        final ApplicationInfo info;
        final String label;
        final int existing;

        AppItem(ApplicationInfo info, String label, int existing) {
            this.info = info;
            this.label = label;
            this.existing = existing;
        }
    }

    private final class AppAdapter extends BaseAdapter implements Filterable {
        private List<AppItem> shown = new ArrayList<>(allApps);

        @Override public int getCount() { return shown.size(); }
        @Override public AppItem getItem(int position) { return shown.get(position); }
        @Override public long getItemId(int position) { return shown.get(position).info.packageName.hashCode(); }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            AppItem item = getItem(position);
            LinearLayout row;
            ImageView icon;
            LinearLayout textBox;
            if (convertView instanceof LinearLayout) {
                row = (LinearLayout) convertView;
                icon = (ImageView) row.getChildAt(0);
                textBox = (LinearLayout) row.getChildAt(1);
            } else {
                row = new LinearLayout(AppPickerActivity.this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackgroundColor(Ui.color(AppPickerActivity.this, R.color.surface));
                int horizontal = Ui.dp(AppPickerActivity.this, 16);
                int vertical = Ui.dp(AppPickerActivity.this, 12);
                row.setPadding(horizontal, vertical, horizontal, vertical);
                icon = new ImageView(AppPickerActivity.this);
                LinearLayout.LayoutParams iconParams = new LinearLayout.LayoutParams(Ui.dp(AppPickerActivity.this, 44), Ui.dp(AppPickerActivity.this, 44));
                iconParams.rightMargin = Ui.dp(AppPickerActivity.this, 14);
                icon.setLayoutParams(iconParams);
                icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                row.addView(icon);
                textBox = new LinearLayout(AppPickerActivity.this);
                textBox.setOrientation(LinearLayout.VERTICAL);
                textBox.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                row.addView(textBox);
            }
            String packageName = item.info.packageName;
            icon.setTag(packageName);
            Drawable cached = iconCache.get(packageName);
            if (cached != null) {
                icon.setImageDrawable(cached);
            } else {
                icon.setImageResource(android.R.drawable.sym_def_app_icon);
                executor.execute(() -> {
                    Drawable drawable = CloneInventory.icon(AppPickerActivity.this, packageName);
                    if (drawable != null) iconCache.put(packageName, drawable);
                    runOnUiThread(() -> {
                        if (!destroyed && packageName.equals(icon.getTag())) {
                            icon.setImageDrawable(drawable);
                        }
                    });
                });
            }
            if (textBox.getChildCount() < 2) {
                textBox.addView(text("", 16, R.color.text, true));
                TextView detailView = text("", 12, R.color.muted, false);
                detailView.setSingleLine(true);
                detailView.setEllipsize(android.text.TextUtils.TruncateAt.END);
                textBox.addView(detailView);
            }
            ((TextView) textBox.getChildAt(0)).setText(item.label);
            String detail = packageName;
            if (AppCompatibility.isBlocked(packageName)) detail += "  ·  ⚠ 已知不支持分身";
            if (item.existing > 0) detail += "  ·  已有 " + item.existing + " 个分身";
            if ((item.info.flags & ApplicationInfo.FLAG_SYSTEM) != 0) detail += "  ·  系统应用";
            ((TextView) textBox.getChildAt(1)).setText(detail);
            return row;
        }

        @Override public Filter getFilter() {
            return new Filter() {
                @Override protected FilterResults performFiltering(CharSequence constraint) {
                    String query = constraint == null ? "" : constraint.toString().trim().toLowerCase(Locale.CHINA);
                    List<AppItem> result = new ArrayList<>();
                    for (AppItem item : allApps) {
                        if (query.isEmpty() || item.label.toLowerCase(Locale.CHINA).contains(query)
                                || item.info.packageName.toLowerCase(Locale.CHINA).contains(query)) {
                            result.add(item);
                        }
                    }
                    FilterResults filterResults = new FilterResults();
                    filterResults.values = result;
                    filterResults.count = result.size();
                    return filterResults;
                }

                @Override protected void publishResults(CharSequence constraint, FilterResults results) {
                    shown = (List<AppItem>) results.values;
                    count.setText(getString(R.string.app_count_format, shown.size()));
                    notifyDataSetChanged();
                }
            };
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        executor.shutdownNow();
        iconCache.evictAll();
        super.onDestroy();
    }
}
