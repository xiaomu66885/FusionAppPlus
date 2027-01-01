package com.fusionstudio.filetree;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.app.Activity;
import android.app.Dialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Environment;
import android.provider.OpenableColumns;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.aluaide.d.b.n;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 编辑页右侧「项目文件」边栏。
 *
 * 与原始 n 文件列表保持一致的回调语义：
 *  - 点击文件：callback.c(file) 交给编辑器打开；
 *  - 重命名：重命名后 callback.a(oldFile, newFile) 同步编辑器里的文件路径；
 *  - 删除：磁盘删除后 callback.b(deletedFiles) 让编辑器清理已失效的文件；
 *  - 不引入额外的“当前操作目录”状态：新建/导入落在当前编辑文件所在目录（没有则项目根），
 *    长按某个文件夹/文件时，菜单中的新建动作直接作用于该文件夹（或该文件的父目录）。
 */
public class ProjectFileTreeDialogFragment {

    /** 编辑页 DrawerLayout 的固定 id（public.xml 中固定为 0x7f0900dd） */
    private static final int DRAWER_ID = 0x7f0900dd;
    private static final int REQ_IMPORT = 4321;
    private static final String PANEL_TAG = "fusion_file_tree_panel";
    private static final int MAX_NAME = 40;
    private static final int MAX_DEPTH = 24;

    private static int C_TEXT = com.android.aluaide.project.Ui.C_TEXT;
    private static int C_SUBTEXT = com.android.aluaide.project.Ui.C_SUB;
    private static int C_ACCENT = com.android.aluaide.project.Ui.C_ACCENT;
    private static int C_ACCENT_DARK = com.android.aluaide.project.Ui.C_ACCENT_DARK;
    private static int C_DANGER = com.android.aluaide.project.Ui.C_DANGER;
    private static int C_FOLDER = com.android.aluaide.project.Ui.C_ACCENT_DARK;
    private static int C_FILE = com.android.aluaide.project.Ui.C_HINT;
    private static int C_HINT_ICON = com.android.aluaide.project.Ui.C_HINT;
    private static int C_GREEN = com.android.aluaide.project.Ui.C_SUCCESS;

    /** Re-resolves the palette for the current day / night configuration. */
    private static void refreshPalette(Context c) {
        if (c == null) return;
        C_TEXT = com.android.aluaide.project.Ui.text(c);
        C_SUBTEXT = com.android.aluaide.project.Ui.subText(c);
        C_ACCENT = com.android.aluaide.project.Ui.accent(c);
        C_ACCENT_DARK = com.android.aluaide.project.Ui.accentDark(c);
        C_DANGER = com.android.aluaide.project.Ui.danger(c);
        C_FOLDER = C_ACCENT_DARK;
        C_FILE = com.android.aluaide.project.Ui.hint(c);
        C_HINT_ICON = C_FILE;
        C_GREEN = com.android.aluaide.project.Ui.success(c);
    }

    private static final Typeface TF_MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final Typeface TF_REGULAR = Typeface.create("sans-serif", Typeface.NORMAL);

    // ================= 状态 =================
    private static File rootDir;
    private static File currentFile;
    private static n.d callback;
    private static DrawerLayout drawerLayout;
    private static FrameLayout panelView;
    private static TextView titleView;
    private static TextView pathView;
    private static TextView emptyView;
    private static TextView snackText;
    private static View snackView;
    private static RecyclerView listView;
    private static TreeAdapter adapter;
    private static final List<Node> nodes = new ArrayList<Node>();
    private static String treeFilter = "";
    private static final Set<String> expanded = new HashSet<String>();
    private static File importDir;
    private static Runnable snackHide;

    private static Dialog sheetDialog;
    private static View sheetView;
    private static View sheetBackdrop;
    private static boolean sheetClosing;

    private ProjectFileTreeDialogFragment() {
    }

    // ================= 对外入口 =================

    /**
     * 由编辑页「文件」按钮调用：把项目文件树作为右侧边栏打开。
     *
     * @param projectRoot     整个项目的根目录（来自 EditorActivity 的 project_dir_key）
     * @param currentFilePath 当前编辑文件的绝对路径，可为空
     */
    public static void openPanel(Activity activity, String projectRoot, String currentFilePath, n.d cb) {
        if (activity == null || activity.isFinishing()) return;
        refreshPalette(activity);
        callback = cb;
        rootDir = new File(resolveRoot(projectRoot, currentFilePath));
        currentFile = resolveCurrentFile(currentFilePath);

        treeFilter = "";
        expanded.clear();
        expanded.add(rootDir.getAbsolutePath());
        if (currentFile != null) expandAncestors(currentFile.getParentFile());

        if (!attachToDrawer(activity)) return;

        titleView.setText(rootDir.getName() == null || rootDir.getName().length() == 0
                ? "项目文件" : rootDir.getName());
        pathView.setText(rootDir.getAbsolutePath());
        rebuildTree();

        final DrawerLayout dl = drawerLayout;
        if (dl.isDrawerOpen(Gravity.END)) {
            scrollToCurrent(false);
            return;
        }
        final Runnable open = new Runnable() {
            @Override
            public void run() {
                if (dl.isDrawerOpen(Gravity.END)) return;
                dl.openDrawer(Gravity.END, true);
            }
        };
        // 新加入 DrawerLayout 的视图要先完成一次布局拿到真实宽度，再带动画打开
        if (panelView.getWidth() > 0) {
            dl.post(open);
        } else {
            panelView.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
                @Override
                public void onLayoutChange(View v, int l, int t, int r, int b,
                                           int ol, int ot, int or, int ob) {
                    if (r - l <= 0) return;
                    v.removeOnLayoutChangeListener(this);
                    dl.post(open);
                }
            });
        }
        scrollToCurrent(false);
    }

    /** 编辑页返回键：右侧文件树（或它的长按菜单）开着时先收起，返回 true 表示已消费 */
    public static boolean onBackPressed(Activity activity) {
        if (sheetDialog != null) {
            hideSheet();
            return true;
        }
        if (drawerLayout != null && panelView != null
                && panelView.getContext() == activity
                && drawerLayout.isDrawerOpen(Gravity.END)) {
            dismissSheetNow();
            drawerLayout.closeDrawer(panelView, true);
            return true;
        }
        return false;
    }

    /** 导入文件选择器的回调，由 EditorActivity.onActivityResult 转发 */
    public static boolean handleActivityResult(final Activity activity, int requestCode,
                                               int resultCode, Intent data) {
        if (requestCode != REQ_IMPORT) return false;
        if (activity == null || resultCode != Activity.RESULT_OK || data == null) return true;

        final List<Uri> uris = new ArrayList<Uri>();
        ClipData clip = data.getClipData();
        if (clip != null) {
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) uris.add(u);
            }
        }
        Uri single = data.getData();
        if (single != null) uris.add(single);
        if (uris.isEmpty()) return true;

        final File dir = (importDir != null && importDir.isDirectory()) ? importDir : rootDir;
        if (dir == null) return true;

        final Context app = activity.getApplicationContext();
        new Thread(new Runnable() {
            @Override
            public void run() {
                final List<File> copied = new ArrayList<File>();
                for (Uri u : uris) {
                    try {
                        File dest = copyInto(app, u, dir);
                        if (dest != null) copied.add(dest);
                    } catch (Throwable ignored) {
                    }
                }
                activity.runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (activity.isFinishing()) return;
                        if (panelView == null || panelView.getContext() != activity) return;
                        if (copied.isEmpty()) {
                            showSnack("导入失败");
                            return;
                        }
                        expandAncestors(dir);
                        rebuildTree();
                        revealIndex(indexOfPath(copied.get(copied.size() - 1).getAbsolutePath()), true);
                        showSnack(copied.size() == 1 ? "文件导入成功" : "已导入 " + copied.size() + " 个文件");
                    }
                });
            }
        }).start();
        return true;
    }

    // ================= 面板装配 =================

    private static boolean attachToDrawer(Activity activity) {
        View v = activity.findViewById(DRAWER_ID);
        if (!(v instanceof DrawerLayout)) return false;
        DrawerLayout dl = (DrawerLayout) v;
        drawerLayout = dl;

        View existing = dl.findViewWithTag(PANEL_TAG);
        if (existing instanceof FrameLayout && existing.getContext() == activity) {
            panelView = (FrameLayout) existing;
            bindPanel(activity, panelView);
            return true;
        }
        if (existing != null) dl.removeView(existing);

        FrameLayout panel = (FrameLayout) inflate(activity, layoutId(activity, "fusion_ft_panel"));
        panel.setTag(PANEL_TAG);
        panel.setElevation(dp(activity, 8));
        panelView = panel;
        nodes.clear();
        bindPanel(activity, panel);

        float density = activity.getResources().getDisplayMetrics().density;
        int base = dl.getWidth() > 0 ? dl.getWidth()
                : activity.getResources().getDisplayMetrics().widthPixels;
        int width = Math.min(Math.round(300f * density), Math.round(base * 0.86f));
        DrawerLayout.LayoutParams lp = new DrawerLayout.LayoutParams(
                width, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END);
        dl.addView(panel, lp);
        dl.addDrawerListener(new DrawerLayout.SimpleDrawerListener() {
            @Override
            public void onDrawerClosed(@NonNull View drawerView) {
                if (drawerView == panelView) {
                    dismissSheetNow();
                    hideSnackNow();
                }
            }
        });
        return true;
    }

    private static void bindPanel(final Activity activity, FrameLayout panel) {
        titleView = panel.findViewById(idOf(activity, "ft_title"));
        pathView = panel.findViewById(idOf(activity, "ft_path"));
        snackText = panel.findViewById(idOf(activity, "ft_snack_text"));
        snackView = panel.findViewById(idOf(activity, "ft_snack"));
        ((ImageView) panel.findViewById(idOf(activity, "ft_snack_icon")))
                .setImageDrawable(new CheckIcon(C_GREEN));

        ((ImageView) panel.findViewById(idOf(activity, "ft_close_icon")))
                .setImageDrawable(com.android.aluaide.project.Ui.icon(
                        activity, "ic_close_24dp", C_SUBTEXT, 20f).getDrawable());
        panel.findViewById(idOf(activity, "ft_close")).setOnClickListener(v -> closeDrawer());

        ((ImageView) panel.findViewById(idOf(activity, "ft_icon_refresh")))
                .setImageDrawable(com.android.aluaide.project.Ui.icon(
                        activity, "ic_baseline_repeat_24", C_SUBTEXT, 20f).getDrawable());
        panel.findViewById(idOf(activity, "ft_refresh")).setOnClickListener(v -> rebuildTree());

        ((ImageView) panel.findViewById(idOf(activity, "ft_icon_new")))
                .setImageDrawable(com.android.aluaide.project.Ui.icon(
                        activity, "ic_add_24dp", C_SUBTEXT, 20f).getDrawable());
        panel.findViewById(idOf(activity, "ft_btn_new")).setOnClickListener(v -> {
            android.widget.PopupMenu menu = new android.widget.PopupMenu(activity, v);
            menu.getMenu().add(0, 1, 0, "新建文件");
            menu.getMenu().add(0, 2, 1, "新建文件夹");
            menu.getMenu().add(0, 3, 2, "导入文件");
            menu.setOnMenuItemClickListener(item -> {
                if (item.getItemId() == 1) {
                    showNameDialog(activity, targetDir(), false, null);
                } else if (item.getItemId() == 2) {
                    showNameDialog(activity, targetDir(), true, null);
                } else {
                    startImport(activity, targetDir());
                }
                return true;
            });
            menu.show();
        });

        emptyView = panel.findViewById(idOf(activity, "ft_empty"));
        listView = panel.findViewById(idOf(activity, "ft_list"));
        if (listView.getLayoutManager() == null) {
            listView.setLayoutManager(new LinearLayoutManager(activity));
        }
        if (listView.getAdapter() instanceof TreeAdapter) {
            adapter = (TreeAdapter) listView.getAdapter();
        } else {
            DefaultItemAnimator animator = new DefaultItemAnimator();
            animator.setSupportsChangeAnimations(false);
            animator.setAddDuration(180);
            animator.setRemoveDuration(140);
            animator.setMoveDuration(180);
            listView.setItemAnimator(animator);
            adapter = new TreeAdapter(activity);
            listView.setAdapter(adapter);
        }
    }

    // ================= 文件树数据 =================

    private static final class Node {
        final File file;
        final String path;
        final String name;
        final boolean dir;
        final int depth;
        final boolean current;

        Node(File f, int depth, boolean current) {
            this.file = f;
            this.path = f.getAbsolutePath();
            this.name = f.getName();
            this.dir = f.isDirectory();
            this.depth = depth;
            this.current = current;
        }
    }

    private static void rebuildTree() {
        final List<Node> oldList = new ArrayList<Node>(nodes);
        final List<Node> next = new ArrayList<Node>();
        if (rootDir != null && rootDir.isDirectory()) collect(rootDir, 0, next);
        if (adapter == null) {
            nodes.clear();
            nodes.addAll(next);
            return;
        }
        DiffUtil.DiffResult result = DiffUtil.calculateDiff(new DiffUtil.Callback() {
            @Override
            public int getOldListSize() {
                return oldList.size();
            }

            @Override
            public int getNewListSize() {
                return next.size();
            }

            @Override
            public boolean areItemsTheSame(int o, int n) {
                return oldList.get(o).path.equals(next.get(n).path);
            }

            @Override
            public boolean areContentsTheSame(int o, int n) {
                Node a = oldList.get(o);
                Node b = next.get(n);
                return a.dir == b.dir && a.depth == b.depth
                        && a.current == b.current && a.name.equals(b.name);
            }
        });
        nodes.clear();
        nodes.addAll(next);
        result.dispatchUpdatesTo(adapter);
        if (emptyView != null) {
            emptyView.setVisibility(nodes.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private static final Comparator<File> BY_NAME = new Comparator<File>() {
        @Override
        public int compare(File a, File b) {
            return a.getName().toLowerCase(Locale.ROOT)
                    .compareTo(b.getName().toLowerCase(Locale.ROOT));
        }
    };

    private static void collect(File dir, int depth, List<Node> out) {
        if (depth > MAX_DEPTH) return;
        if (treeFilter != null && !treeFilter.isEmpty()) {
            collectMatching(dir, depth, out, treeFilter,
                    currentFile != null ? currentFile.getAbsolutePath() : null);
            return;
        }
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return;

        List<File> dirs = new ArrayList<File>();
        List<File> leaves = new ArrayList<File>();
        for (File f : files) {
            if (f.isDirectory()) dirs.add(f);
            else leaves.add(f);
        }
        Comparator<File> byName = new Comparator<File>() {
            @Override
            public int compare(File a, File b) {
                return a.getName().toLowerCase(Locale.ROOT)
                        .compareTo(b.getName().toLowerCase(Locale.ROOT));
            }
        };
        Collections.sort(dirs, byName);
        Collections.sort(leaves, byName);

        String cur = currentFile != null ? currentFile.getAbsolutePath() : null;
        for (File d : dirs) {
            out.add(new Node(d, depth, false));
            if (expanded.contains(d.getAbsolutePath())) collect(d, depth + 1, out);
        }
        for (File f : leaves) {
            out.add(new Node(f, depth, cur != null && cur.equals(f.getAbsolutePath())));
        }
    }

    private static boolean collectMatching(File dir, int depth, List<Node> out,
                                           String needle, String cur) {
        if (depth > MAX_DEPTH) return false;
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return false;
        List<File> dirs = new ArrayList<File>();
        List<File> leaves = new ArrayList<File>();
        for (File f : files) {
            if (f.isDirectory()) dirs.add(f);
            else leaves.add(f);
        }
        Collections.sort(dirs, BY_NAME);
        Collections.sort(leaves, BY_NAME);
        boolean any = false;
        for (File d : dirs) {
            boolean selfMatch = d.getName().toLowerCase(Locale.ROOT).contains(needle);
            List<Node> sub = new ArrayList<Node>();
            boolean childMatch = collectMatching(d, depth + 1, sub, needle, cur);
            if (selfMatch || childMatch) {
                out.add(new Node(d, depth, false));
                if (selfMatch) {
                    collectAll(d, depth + 1, out, cur);
                } else {
                    out.addAll(sub);
                }
                any = true;
            }
        }
        for (File f : leaves) {
            if (f.getName().toLowerCase(Locale.ROOT).contains(needle)) {
                out.add(new Node(f, depth, cur != null && cur.equals(f.getAbsolutePath())));
                any = true;
            }
        }
        return any;
    }

    private static void collectAll(File dir, int depth, List<Node> out, String cur) {
        if (depth > MAX_DEPTH) return;
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return;
        List<File> dirs = new ArrayList<File>();
        List<File> leaves = new ArrayList<File>();
        for (File f : files) {
            if (f.isDirectory()) dirs.add(f);
            else leaves.add(f);
        }
        Collections.sort(dirs, BY_NAME);
        Collections.sort(leaves, BY_NAME);
        for (File d : dirs) {
            out.add(new Node(d, depth, false));
            collectAll(d, depth + 1, out, cur);
        }
        for (File f : leaves) {
            out.add(new Node(f, depth, cur != null && cur.equals(f.getAbsolutePath())));
        }
    }

    private static void expandAncestors(File dir) {
        if (rootDir == null || dir == null) return;
        String rootPath = rootDir.getAbsolutePath();
        File p = dir;
        while (p != null) {
            String path = p.getAbsolutePath();
            if (path.equals(rootPath)) break;
            if (!path.startsWith(rootPath + File.separator)) return;
            expanded.add(path);
            p = p.getParentFile();
        }
    }

    private static int indexOfPath(String path) {
        if (path == null) return -1;
        for (int i = 0; i < nodes.size(); i++) {
            if (nodes.get(i).path.equals(path)) return i;
        }
        return -1;
    }

    private static void scrollToCurrent(final boolean smooth) {
        revealIndex(currentFile != null ? indexOfPath(currentFile.getAbsolutePath()) : -1, smooth);
    }

    private static void revealIndex(final int index, final boolean smooth) {
        if (index < 0 || listView == null) return;
        listView.post(new Runnable() {
            @Override
            public void run() {
                if (listView == null) return;
                RecyclerView.LayoutManager lm = listView.getLayoutManager();
                if (!(lm instanceof LinearLayoutManager)) return;
                if (smooth) {
                    listView.smoothScrollToPosition(index);
                } else {
                    int offset = Math.max(0, listView.getHeight() / 3);
                    ((LinearLayoutManager) lm).scrollToPositionWithOffset(index, offset);
                }
            }
        });
    }

    // ================= 列表适配器 =================

    private static final class TreeAdapter extends RecyclerView.Adapter<TreeAdapter.Holder> {

        final Context ctx;
        final LayoutInflater inflater;
        final int rowLayout;
        final int idChevron;
        final int idIcon;
        final int idName;
        final int idMore;
        final int bgNormal;
        final int bgSelected;

        TreeAdapter(Context c) {
            ctx = c;
            inflater = LayoutInflater.from(c);
            rowLayout = layoutId(c, "fusion_ft_row");
            idChevron = idOf(c, "ft_row_chevron");
            idIcon = idOf(c, "ft_row_icon");
            idName = idOf(c, "ft_row_name");
            idMore = idOf(c, "ft_row_more");
            bgNormal = drawableId(c, "fusion_ft_row_bg");
            bgSelected = drawableId(c, "fusion_ft_row_sel_bg");
        }

        static final class Holder extends RecyclerView.ViewHolder {
            final LinearLayout row;
            final ImageView chevron;
            final ImageView icon;
            final TextView name;
            final View more;

            Holder(View v, int idChevron, int idIcon, int idName, int idMore) {
                super(v);
                row = (LinearLayout) v;
                chevron = v.findViewById(idChevron);
                icon = v.findViewById(idIcon);
                name = v.findViewById(idName);
                more = v.findViewById(idMore);
            }
        }

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = inflater.inflate(rowLayout, parent, false);
            final Holder holder = new Holder(v, idChevron, idIcon, idName, idMore);
            v.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View view) {
                    int pos = holder.getAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION || pos >= nodes.size()) return;
                    Node node = nodes.get(pos);
                    if (node.dir) toggleFolder(node, holder);
                    else openFile(node);
                }
            });
            v.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View view) {
                    int pos = holder.getAdapterPosition();
                    if (pos == RecyclerView.NO_POSITION || pos >= nodes.size()) return true;
                    if (ctx instanceof Activity) showSheet((Activity) ctx, nodes.get(pos));
                    return true;
                }
            });
            return holder;
        }

        @Override
        public void onBindViewHolder(@NonNull Holder holder, int position) {
            Node node = nodes.get(position);
            int indent = dp(ctx, 12 + node.depth * 18 + (node.dir ? 0 : 20));
            holder.row.setPadding(indent, 0, dp(ctx, 12), 0);

            holder.name.setText(node.name);
            holder.name.setTextColor(node.current ? C_ACCENT_DARK : C_TEXT);
            holder.name.setTypeface(node.current ? TF_MEDIUM : TF_REGULAR);
            holder.row.setBackgroundResource(node.current ? bgSelected : bgNormal);
            ((ImageView) holder.more.findViewById(idOf(ctx, "ft_row_more_icon")))
                    .setImageDrawable(com.android.aluaide.project.Ui.icon(
                            ctx, "ic_more_vert_white_24dp", C_SUBTEXT, 20f).getDrawable());
            holder.more.setOnClickListener(v -> {
                if (ctx instanceof Activity) showSheet((Activity) ctx, node);
            });

            if (node.dir) {
                holder.chevron.setVisibility(View.VISIBLE);
                holder.chevron.setImageDrawable(new ChevronIcon(C_HINT_ICON));
                holder.chevron.setRotation(expanded.contains(node.path) ? 90f : 0f);
                holder.icon.setImageDrawable(new FolderIcon(C_FOLDER));
            } else {
                holder.chevron.setVisibility(View.INVISIBLE);
                holder.icon.setImageDrawable(fileIcon(node.name));
            }
        }

        @Override
        public int getItemCount() {
            return nodes.size();
        }
    }

    private static void toggleFolder(Node node, TreeAdapter.Holder holder) {
        boolean expand = !expanded.contains(node.path);
        if (expand) expanded.add(node.path);
        else expanded.remove(node.path);
        holder.chevron.animate()
                .rotation(expand ? 90f : 0f)
                .setDuration(180)
                .setInterpolator(new DecelerateInterpolator())
                .start();
        rebuildTree();
    }

    private static void openFile(Node node) {
        currentFile = node.file;
        closeDrawer();
        rebuildTree();
        if (callback != null) callback.c(node.file);
    }

    private static void closeDrawer() {
        dismissSheetNow();
        if (drawerLayout != null && panelView != null) {
            drawerLayout.closeDrawer(panelView, true);
        }
    }

    // ================= 长按菜单（底部操作面板） =================

    private static void showSheet(final Activity activity, final Node node) {
        dismissSheetNow();
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;

        final FrameLayout wrap = new FrameLayout(activity);
        final View backdrop = new View(activity);
        backdrop.setBackgroundColor(Color.BLACK);
        backdrop.setAlpha(0f);
        wrap.addView(backdrop, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));

        final View sheet = inflate(activity, layoutId(activity, "fusion_ft_sheet"));
        sheet.setClickable(true);
        wrap.addView(sheet, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));

        ((ImageView) sheet.findViewById(idOf(activity, "ft_sheet_icon")))
                .setImageDrawable(node.dir ? new FolderIcon(C_FOLDER) : new DocIcon(C_SUBTEXT));
        ((TextView) sheet.findViewById(idOf(activity, "ft_sheet_title"))).setText(node.name);

        final LinearLayout items = sheet.findViewById(idOf(activity, "ft_sheet_items"));
        final File parentDir = node.dir ? node.file
                : (node.file.getParentFile() != null ? node.file.getParentFile() : rootDir);

        if (node.dir) {
            items.addView(sheetItem(activity, "新建文件", new FilePlusIcon(C_SUBTEXT), C_TEXT,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            hideSheetWith(new Runnable() {
                                @Override
                                public void run() {
                                    showNameDialog(activity, parentDir, false, null);
                                }
                            });
                        }
                    }));
            items.addView(sheetItem(activity, "新建文件夹", new FolderPlusIcon(C_SUBTEXT), C_TEXT,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            hideSheetWith(new Runnable() {
                                @Override
                                public void run() {
                                    showNameDialog(activity, parentDir, true, null);
                                }
                            });
                        }
                    }));
        }
        items.addView(sheetItem(activity, "重命名", new PencilIcon(C_SUBTEXT), C_TEXT,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideSheetWith(new Runnable() {
                            @Override
                            public void run() {
                                showNameDialog(activity, parentDir, node.dir, node);
                            }
                        });
                    }
                }));
        items.addView(sheetItem(activity, "复制路径", new CopyIcon(C_SUBTEXT), C_TEXT,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideSheetWith(new Runnable() {
                            @Override
                            public void run() {
                                copyPath(activity, node);
                            }
                        });
                    }
                }));
        items.addView(sheetItem(activity, "删除", new TrashIcon(C_SUBTEXT), C_DANGER,
                new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        hideSheetWith(new Runnable() {
                            @Override
                            public void run() {
                                showDeleteDialog(activity, node);
                            }
                        });
                    }
                }));

        // 先测量出面板高度，保证从屏幕外开始滑入
        int widthPx = activity.getResources().getDisplayMetrics().widthPixels;
        sheet.measure(View.MeasureSpec.makeMeasureSpec(widthPx, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int sheetHeight = sheet.getMeasuredHeight();
        sheet.setTranslationY(sheetHeight > 0 ? sheetHeight : dp(activity, 420));

        Dialog dlg = new Dialog(activity) {
            @Override
            public void onBackPressed() {
                hideSheet();
            }
        };
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(wrap);
        dlg.setCanceledOnTouchOutside(false);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            w.setGravity(Gravity.BOTTOM);
            w.setDimAmount(0f);
        }
        backdrop.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                hideSheet();
            }
        });

        sheetDialog = dlg;
        sheetView = sheet;
        sheetBackdrop = backdrop;
        sheetClosing = false;
        dlg.show();

        backdrop.animate().alpha(0.45f).setDuration(200).start();
        sheet.animate().translationY(0f).setDuration(260)
                .setInterpolator(new DecelerateInterpolator()).start();
    }

    private static View sheetItem(Context c, String label, Drawable icon, int textColor,
                                  View.OnClickListener listener) {
        LinearLayout row = new LinearLayout(c);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(c, 14), 0, dp(c, 14), 0);
        row.setBackgroundResource(drawableId(c, "fusion_ft_sheet_item_bg"));
        row.setClickable(true);
        row.setFocusable(true);
        row.setLayoutParams(new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(c, 50)));

        ImageView ic = new ImageView(c);
        ic.setImageDrawable(icon);
        row.addView(ic, new LinearLayout.LayoutParams(dp(c, 20), dp(c, 20)));

        TextView tv = new TextView(c);
        tv.setText(label);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f);
        tv.setTextColor(textColor);
        tv.setIncludeFontPadding(false);
        tv.setSingleLine(true);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tlp.leftMargin = dp(c, 14);
        row.addView(tv, tlp);

        row.setOnClickListener(listener);
        return row;
    }

    private static void hideSheet() {
        hideSheetWith(null);
    }

    private static void hideSheetWith(final Runnable after) {
        final Dialog dlg = sheetDialog;
        if (dlg == null) {
            if (after != null) after.run();
            return;
        }
        if (sheetClosing) return;
        sheetClosing = true;

        final View sheet = sheetView;
        final View backdrop = sheetBackdrop;
        if (backdrop != null) backdrop.animate().alpha(0f).setDuration(180).start();
        if (sheet != null && sheet.getHeight() > 0) {
            sheet.animate().translationY(sheet.getHeight()).setDuration(200)
                    .setInterpolator(new AccelerateInterpolator())
                    .setListener(new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            finishSheet(dlg);
                            if (after != null) after.run();
                        }
                    }).start();
        } else {
            finishSheet(dlg);
            if (after != null) after.run();
        }
    }

    private static void finishSheet(Dialog dlg) {
        if (sheetDialog == dlg) {
            sheetDialog = null;
            sheetView = null;
            sheetBackdrop = null;
            sheetClosing = false;
        }
        if (dlg != null) {
            try {
                if (dlg.isShowing()) dlg.dismiss();
            } catch (Throwable ignored) {
            }
        }
    }

    private static void dismissSheetNow() {
        Dialog dlg = sheetDialog;
        sheetDialog = null;
        sheetView = null;
        sheetBackdrop = null;
        sheetClosing = false;
        if (dlg != null) {
            try {
                if (dlg.isShowing()) dlg.dismiss();
            } catch (Throwable ignored) {
            }
        }
    }

    // ================= 新建 / 重命名 / 删除 =================

    private static void showNameDialog(final Activity activity, final File parentDir,
                                       final boolean isDir, final Node renameNode) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        final File dir = (parentDir != null && parentDir.isDirectory()) ? parentDir : rootDir;
        if (dir == null) return;

        final View content = inflate(activity, layoutId(activity, "fusion_ft_dialog"));
        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(content);
        dlg.setCanceledOnTouchOutside(true);

        final TextView title = content.findViewById(idOf(activity, "ft_dlg_title"));
        final TextView sub = content.findViewById(idOf(activity, "ft_dlg_sub"));
        final EditText input = content.findViewById(idOf(activity, "ft_dlg_input"));
        final TextView count = content.findViewById(idOf(activity, "ft_dlg_count"));
        final TextView error = content.findViewById(idOf(activity, "ft_dlg_error"));
        final TextView ok = content.findViewById(idOf(activity, "ft_dlg_ok"));
        final TextView cancel = content.findViewById(idOf(activity, "ft_dlg_cancel"));
        ((ImageView) content.findViewById(idOf(activity, "ft_dlg_input_icon")))
                .setImageDrawable(new PencilIcon(C_HINT_ICON));

        if (renameNode != null) {
            title.setText("重命名");
            sub.setVisibility(View.GONE);
            input.setText(renameNode.name);
            input.setSelection(renameNode.name.length());
            ok.setText("确定");
        } else {
            title.setText(isDir ? "新建文件夹" : "新建文件");
            sub.setText("创建到 · " + relative(dir));
            input.setHint(isDir ? "文件夹名称" : "文件名，如 main.lua");
            ok.setText("创建");
        }
        updateCount(count, input);
        input.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int st, int c, int a) {
            }

            @Override
            public void onTextChanged(CharSequence s, int st, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                updateCount(count, input);
                if (error.getVisibility() == View.VISIBLE) error.setVisibility(View.GONE);
            }
        });

        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(screenW - dp(activity, 48), dp(activity, 360)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setDimAmount(0.38f);
            w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
                    | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                String raw = input.getText().toString().trim();
                String name = raw;
                if (renameNode == null && !isDir) name = withLuaExt(raw);
                String err = validateName(name, dir, renameNode != null ? renameNode.file : null);
                if (err != null) {
                    error.setText(err);
                    error.setVisibility(View.VISIBLE);
                    return;
                }
                File dest = new File(dir, name);
                if (renameNode != null) {
                    if (name.equals(renameNode.name)) {
                        dlg.dismiss();
                        return;
                    }
                    doRename(renameNode, dest, error, dlg);
                } else {
                    doCreate(dir, dest, isDir, error, dlg);
                }
            }
        });

        dlg.show();
        input.requestFocus();
    }

    private static void doCreate(File dir, File dest, boolean isDir, TextView error, Dialog dlg) {
        boolean ok;
        try {
            if (isDir) {
                ok = dest.mkdirs() || dest.isDirectory();
            } else {
                if (dir != null && !dir.exists()) dir.mkdirs();
                ok = dest.createNewFile() || dest.isFile();
            }
        } catch (Throwable t) {
            ok = false;
        }
        if (!ok) {
            error.setText(isDir ? "文件夹创建失败" : "文件创建失败");
            error.setVisibility(View.VISIBLE);
            return;
        }
        dlg.dismiss();
        expandAncestors(dest.getParentFile());
        rebuildTree();
        revealIndex(indexOfPath(dest.getAbsolutePath()), true);
        showSnack(isDir ? "文件夹创建成功" : "文件创建成功");
    }

    private static void doRename(Node node, File dest, TextView error, Dialog dlg) {
        File old = node.file;
        String oldPath = old.getAbsolutePath();
        String newPath = dest.getAbsolutePath();
        boolean ok;
        try {
            ok = old.renameTo(dest);
        } catch (Throwable t) {
            ok = false;
        }
        if (!ok) {
            error.setText("重命名失败");
            error.setVisibility(View.VISIBLE);
            return;
        }
        dlg.dismiss();
        File oldCurrent = currentFile;
        File newCurrent = null;
        if (oldCurrent != null) {
            String cp = oldCurrent.getAbsolutePath();
            if (cp.equals(oldPath)) {
                newCurrent = dest;
            } else if (cp.startsWith(oldPath + File.separator)) {
                newCurrent = new File(newPath + cp.substring(oldPath.length()));
            }
        }
        if (newCurrent != null) currentFile = newCurrent;
        remapExpanded(oldPath, newPath);
        if (callback != null) {
            File notifyOld = old;
            File notifyNew = dest;
            // 正在编辑的文件位于被重命名的文件夹内时，要同步的是这个文件的新路径
            if (oldCurrent != null && newCurrent != null
                    && !newCurrent.getAbsolutePath().equals(oldCurrent.getAbsolutePath())) {
                notifyOld = oldCurrent;
                notifyNew = newCurrent;
            }
            try {
                callback.a(notifyOld, notifyNew);
            } catch (Throwable ignored) {
            }
        }
        rebuildTree();
        revealIndex(indexOfPath(newPath), true);
        showSnack("重命名成功");
    }

    private static void remapExpanded(String oldPath, String newPath) {
        List<String> remove = new ArrayList<String>();
        List<String> add = new ArrayList<String>();
        for (String p : expanded) {
            if (p.equals(oldPath)) {
                remove.add(p);
                add.add(newPath);
            } else if (p.startsWith(oldPath + File.separator)) {
                remove.add(p);
                add.add(newPath + p.substring(oldPath.length()));
            }
        }
        expanded.removeAll(remove);
        expanded.addAll(add);
    }

    private static void showDeleteDialog(final Activity activity, final Node node) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        final View content = inflate(activity, layoutId(activity, "fusion_ft_dialog"));
        final Dialog dlg = new Dialog(activity);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        dlg.setContentView(content);
        dlg.setCanceledOnTouchOutside(true);

        TextView title = content.findViewById(idOf(activity, "ft_dlg_title"));
        TextView sub = content.findViewById(idOf(activity, "ft_dlg_sub"));
        TextView msg = content.findViewById(idOf(activity, "ft_dlg_msg"));
        View box = content.findViewById(idOf(activity, "ft_dlg_input_box"));
        TextView ok = content.findViewById(idOf(activity, "ft_dlg_ok"));
        TextView cancel = content.findViewById(idOf(activity, "ft_dlg_cancel"));

        title.setText("删除「" + node.name + "」？");
        sub.setVisibility(View.GONE);
        box.setVisibility(View.GONE);
        msg.setVisibility(View.VISIBLE);
        msg.setText(node.dir ? "该文件夹及其中所有内容将被永久删除，无法撤销。"
                : "该文件将被永久删除，无法撤销。");
        ok.setText("删除");
        ok.setTextColor(C_DANGER);

        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int screenW = activity.getResources().getDisplayMetrics().widthPixels;
            w.setLayout(Math.min(screenW - dp(activity, 48), dp(activity, 360)),
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            w.setGravity(Gravity.CENTER);
            w.setDimAmount(0.38f);
        }

        cancel.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
            }
        });
        ok.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                dlg.dismiss();
                doDelete(node);
            }
        });
        dlg.show();
    }

    private static void doDelete(Node node) {
        boolean isDir = node.dir;
        String path = node.path;
        List<File> deleted = new ArrayList<File>();
        deleteRecursive(node.file, deleted);

        if (currentFile != null) {
            String cp = currentFile.getAbsolutePath();
            if (cp.equals(path) || cp.startsWith(path + File.separator)) currentFile = null;
        }
        List<String> drop = new ArrayList<String>();
        for (String e : expanded) {
            if (e.equals(path) || e.startsWith(path + File.separator)) drop.add(e);
        }
        expanded.removeAll(drop);

        if (callback != null && !deleted.isEmpty()) {
            try {
                callback.b(deleted);
            } catch (Throwable ignored) {
            }
        }
        rebuildTree();
        showSnack(isDir ? "文件夹已删除" : "文件已删除");
    }

    private static boolean deleteRecursive(File f, List<File> out) {
        if (f == null || !f.exists()) return false;
        boolean ok = true;
        if (f.isDirectory()) {
            File[] children = f.listFiles();
            if (children != null) {
                for (File c : children) ok = deleteRecursive(c, out) && ok;
            }
        }
        boolean done = f.delete();
        if (done) out.add(f);
        return ok && done;
    }

    private static void copyPath(Activity activity, Node node) {
        ClipboardManager cm = (ClipboardManager) activity.getSystemService(Context.CLIPBOARD_SERVICE);
        if (cm != null) {
            try {
                cm.setPrimaryClip(ClipData.newPlainText("path", node.path));
            } catch (Throwable ignored) {
            }
        }
        showSnack("路径已复制");
    }

    // ================= 导入 =================

    private static void startImport(Activity activity, File dir) {
        if (activity == null || activity.isFinishing() || activity.isDestroyed()) return;
        importDir = (dir != null && dir.isDirectory()) ? dir : rootDir;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType("*/*");
        intent.putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true);
        try {
            activity.startActivityForResult(intent, REQ_IMPORT);
        } catch (Throwable t) {
            showSnack("没有可用的文件选择器");
        }
    }

    private static File copyInto(Context ctx, Uri uri, File dir) throws Exception {
        String name = displayName(ctx, uri);
        if (name == null || name.length() == 0) name = "import_file";
        name = sanitizeFileName(name);
        if (!dir.exists()) dir.mkdirs();
        File dest = uniqueFile(dir, name);
        InputStream in = ctx.getContentResolver().openInputStream(uri);
        if (in == null) return null;
        try {
            FileOutputStream out = new FileOutputStream(dest);
            try {
                copyStream(in, out);
            } finally {
                try {
                    out.close();
                } catch (Throwable ignored) {
                }
            }
        } finally {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
        }
        return dest;
    }

    private static String displayName(Context ctx, Uri uri) {
        Cursor c = null;
        try {
            c = ctx.getContentResolver().query(uri,
                    new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) {
                    String s = c.getString(idx);
                    if (s != null && s.length() > 0) return s;
                }
            }
        } catch (Throwable ignored) {
        } finally {
            if (c != null) {
                try {
                    c.close();
                } catch (Throwable ignored) {
                }
            }
        }
        String last = uri.getLastPathSegment();
        if (last != null) {
            int slash = Math.max(last.lastIndexOf('/'), last.lastIndexOf(':'));
            if (slash >= 0) last = last.substring(slash + 1);
        }
        return last;
    }

    private static String sanitizeFileName(String name) {
        StringBuilder sb = new StringBuilder(name.length());
        for (int i = 0; i < name.length(); i++) {
            char ch = name.charAt(i);
            if (ch == '/' || ch == '\\' || ch == '\0' || ch < 0x20) sb.append('_');
            else sb.append(ch);
        }
        String out = sb.toString().trim();
        while (out.startsWith(".")) out = out.substring(1);
        if (out.length() == 0) out = "import_file";
        if (out.length() > 80) {
            int dot = out.lastIndexOf('.');
            if (dot > 0 && out.length() - dot <= 12) {
                out = out.substring(0, 80 - (out.length() - dot)) + out.substring(dot);
            } else {
                out = out.substring(0, 80);
            }
        }
        return out;
    }

    private static File uniqueFile(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String base = name;
        String ext = "";
        int dot = name.lastIndexOf('.');
        if (dot > 0) {
            base = name.substring(0, dot);
            ext = name.substring(dot);
        }
        for (int i = 1; i < 1000; i++) {
            File c = new File(dir, base + " (" + i + ")" + ext);
            if (!c.exists()) return c;
        }
        return new File(dir, base + "_" + System.currentTimeMillis() + ext);
    }

    private static void copyStream(InputStream in, OutputStream out) throws Exception {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        out.flush();
    }

    // ================= 顶部提示 =================

    private static void showSnack(final String text) {
        if (snackView == null || snackText == null) return;
        final View v = snackView;
        final Context c = v.getContext();
        if (snackHide != null) v.removeCallbacks(snackHide);
        v.animate().cancel();
        snackText.setText(text);
        v.setVisibility(View.VISIBLE);
        v.setAlpha(0f);
        v.setTranslationY(-dp(c, 14));
        v.animate().alpha(1f).translationY(0f).setDuration(200)
                .setInterpolator(new DecelerateInterpolator()).start();
        snackHide = new Runnable() {
            @Override
            public void run() {
                v.animate().alpha(0f).translationY(-dp(c, 14)).setDuration(160)
                        .setListener(new AnimatorListenerAdapter() {
                            @Override
                            public void onAnimationEnd(Animator animation) {
                                v.setVisibility(View.GONE);
                                v.animate().setListener(null);
                            }
                        }).start();
            }
        };
        v.postDelayed(snackHide, 2000);
    }

    private static void hideSnackNow() {
        if (snackView == null) return;
        if (snackHide != null) snackView.removeCallbacks(snackHide);
        snackView.animate().cancel();
        snackView.setVisibility(View.GONE);
    }

    // ================= 路径与名称工具 =================

    private static String resolveRoot(String projectRoot, String currentFilePath) {
        File dir = asDir(projectRoot);
        if (dir != null) return dir.getAbsolutePath();
        if (currentFilePath != null && currentFilePath.length() > 0) {
            File cf = new File(currentFilePath);
            File parent = cf.isDirectory() ? cf : cf.getParentFile();
            while (parent != null && !parent.isDirectory()) parent = parent.getParentFile();
            if (parent != null) return parent.getAbsolutePath();
        }
        return Environment.getExternalStorageDirectory().getAbsolutePath();
    }

    private static File asDir(String path) {
        if (path == null || path.length() == 0) return null;
        File f = new File(path);
        if (f.isFile()) f = f.getParentFile();
        if (f != null && f.isDirectory()) return f;
        return null;
    }

    private static File resolveCurrentFile(String path) {
        if (path == null || path.length() == 0) return null;
        File f = new File(path);
        if (f.isFile() && isInside(f)) return f;
        return null;
    }

    private static boolean isInside(File f) {
        if (rootDir == null || f == null) return false;
        String rp = rootDir.getAbsolutePath();
        String fp = f.getAbsolutePath();
        return fp.equals(rp) || fp.startsWith(rp + File.separator);
    }

    private static File targetDir() {
        if (currentFile != null) {
            File p = currentFile.getParentFile();
            if (p != null && p.isDirectory() && isInside(p)) return p;
        }
        return rootDir;
    }

    private static String relative(File dir) {
        if (dir == null || rootDir == null) return "项目根目录";
        String rp = rootDir.getAbsolutePath();
        String p = dir.getAbsolutePath();
        if (p.equals(rp)) return "项目根目录";
        if (p.startsWith(rp + File.separator)) return p.substring(rp.length() + 1);
        return dir.getName();
    }

    private static String withLuaExt(String name) {
        if (name == null) return "";
        return name.lastIndexOf('.') <= 0 ? name + ".lua" : name;
    }

    private static String extensionOf(String name) {
        int dot = name.lastIndexOf('.');
        if (dot < 0 || dot == name.length() - 1) return "";
        return name.substring(dot + 1).toLowerCase(Locale.ROOT);
    }

    private static String validateName(String name, File dir, File self) {
        if (name == null || name.length() == 0) return "名称不能为空";
        if (name.length() > MAX_NAME) return "名称不能超过 " + MAX_NAME + " 个字符";
        if (name.equals(".") || name.equals("..")) return "名称不合法";
        if (name.indexOf('/') >= 0 || name.indexOf('\\') >= 0 || name.indexOf('\0') >= 0) {
            return "名称不能包含 / 或 \\";
        }
        File dest = new File(dir, name);
        if (dest.exists() && (self == null
                || !dest.getAbsolutePath().equals(self.getAbsolutePath()))) {
            return dest.isDirectory() ? "已存在同名文件夹" : "已存在同名文件";
        }
        return null;
    }

    private static void updateCount(TextView count, EditText input) {
        if (count != null && input != null) {
            count.setText(input.getText().length() + "/" + MAX_NAME);
        }
    }

    // ================= 基础工具 =================

    private static int idOf(Context c, String name) {
        return c.getResources().getIdentifier(name, "id", c.getPackageName());
    }

    private static int layoutId(Context c, String name) {
        return c.getResources().getIdentifier(name, "layout", c.getPackageName());
    }

    private static int drawableId(Context c, String name) {
        return c.getResources().getIdentifier(name, "drawable", c.getPackageName());
    }

    private static View inflate(Context c, int layoutRes) {
        return LayoutInflater.from(c).inflate(layoutRes, null, false);
    }

    private static int dp(Context c, float value) {
        return Math.round(value * c.getResources().getDisplayMetrics().density);
    }

    // ================= 图标（24 单位网格，代码绘制） =================

    private static Drawable fileIcon(String name) {
        String ext = extensionOf(name);
        if ("lua".equals(ext)) return new CodeIcon(C_ACCENT);
        if ("js".equals(ext) || "ts".equals(ext) || "java".equals(ext) || "kt".equals(ext)
                || "py".equals(ext) || "sh".equals(ext) || "c".equals(ext) || "cpp".equals(ext)
                || "h".equals(ext) || "cs".equals(ext) || "go".equals(ext) || "rs".equals(ext)
                || "json".equals(ext) || "xml".equals(ext) || "html".equals(ext)
                || "css".equals(ext)) {
            return new CodeIcon(C_FILE);
        }
        if ("png".equals(ext) || "jpg".equals(ext) || "jpeg".equals(ext) || "gif".equals(ext)
                || "webp".equals(ext) || "bmp".equals(ext) || "svg".equals(ext)) {
            return new ImageIcon(C_FILE);
        }
        return new DocIcon(C_FILE);
    }

    private abstract static class Icon extends Drawable {
        final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Icon(int color, float strokeWidth) {
            fillPaint.setStyle(Paint.Style.FILL);
            fillPaint.setColor(color);
            strokePaint.setStyle(Paint.Style.STROKE);
            strokePaint.setColor(color);
            strokePaint.setStrokeWidth(strokeWidth);
            strokePaint.setStrokeCap(Paint.Cap.ROUND);
            strokePaint.setStrokeJoin(Paint.Join.ROUND);
        }

        @Override
        public void draw(@NonNull Canvas canvas) {
            Rect b = getBounds();
            int w = b.width();
            int h = b.height();
            if (w <= 0 || h <= 0) return;
            float s = Math.min(w, h) / 24f;
            float dx = b.left + (w - 24f * s) / 2f;
            float dy = b.top + (h - 24f * s) / 2f;
            canvas.save();
            canvas.translate(dx, dy);
            canvas.scale(s, s);
            draw24(canvas);
            canvas.restore();
        }

        abstract void draw24(Canvas c);

        @Override
        public void setAlpha(int alpha) {
        }

        @Override
        public void setColorFilter(ColorFilter colorFilter) {
        }

        @Override
        public int getOpacity() {
            return PixelFormat.TRANSLUCENT;
        }
    }

    private static final class ChevronIcon extends Icon {
        private final Path path = new Path();

        ChevronIcon(int color) {
            super(color, 1.9f);
            path.moveTo(9.6f, 5.6f);
            path.lineTo(16f, 12f);
            path.lineTo(9.6f, 18.4f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(path, strokePaint);
        }
    }

    private static final class CloseIcon extends Icon {
        CloseIcon(int color) {
            super(color, 1.9f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawLine(6.8f, 6.8f, 17.2f, 17.2f, strokePaint);
            c.drawLine(17.2f, 6.8f, 6.8f, 17.2f, strokePaint);
        }
    }

    private static final class CheckIcon extends Icon {
        private final Path path = new Path();

        CheckIcon(int color) {
            super(color, 2.1f);
            path.moveTo(5.0f, 12.6f);
            path.lineTo(9.8f, 17.4f);
            path.lineTo(19.0f, 7.2f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(path, strokePaint);
        }
    }

    private static final class FolderIcon extends Icon {
        private final Path path = new Path();

        FolderIcon(int color) {
            super(color, 1.0f);
            path.moveTo(3.2f, 8.4f);
            path.cubicTo(3.2f, 7.1f, 4.2f, 6.1f, 5.5f, 6.1f);
            path.lineTo(9.3f, 6.1f);
            path.lineTo(11.2f, 8.0f);
            path.lineTo(18.5f, 8.0f);
            path.cubicTo(19.8f, 8.0f, 20.8f, 9.0f, 20.8f, 10.3f);
            path.lineTo(20.8f, 17.6f);
            path.cubicTo(20.8f, 18.9f, 19.8f, 19.9f, 18.5f, 19.9f);
            path.lineTo(5.5f, 19.9f);
            path.cubicTo(4.2f, 19.9f, 3.2f, 18.9f, 3.2f, 17.6f);
            path.close();
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(path, fillPaint);
        }
    }

    private static final class FolderPlusIcon extends Icon {
        private final Path folder = new Path();

        FolderPlusIcon(int color) {
            super(color, 1.7f);
            folder.moveTo(3.4f, 8.4f);
            folder.cubicTo(3.4f, 7.2f, 4.4f, 6.2f, 5.6f, 6.2f);
            folder.lineTo(9.2f, 6.2f);
            folder.lineTo(11.1f, 8.1f);
            folder.lineTo(18.4f, 8.1f);
            folder.cubicTo(19.6f, 8.1f, 20.6f, 9.1f, 20.6f, 10.3f);
            folder.lineTo(20.6f, 17.4f);
            folder.cubicTo(20.6f, 18.7f, 19.6f, 19.7f, 18.4f, 19.7f);
            folder.lineTo(5.6f, 19.7f);
            folder.cubicTo(4.4f, 19.7f, 3.4f, 18.7f, 3.4f, 17.4f);
            folder.close();
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(folder, strokePaint);
            c.drawLine(12f, 11.2f, 12f, 16.6f, strokePaint);
            c.drawLine(9.3f, 13.9f, 14.7f, 13.9f, strokePaint);
        }
    }

    private static final class FilePlusIcon extends Icon {
        private final Path doc = new Path();
        private final Path fold = new Path();

        FilePlusIcon(int color) {
            super(color, 1.7f);
            doc.moveTo(6.2f, 3.4f);
            doc.lineTo(13.2f, 3.4f);
            doc.lineTo(17.8f, 8.0f);
            doc.lineTo(17.8f, 18.6f);
            doc.cubicTo(17.8f, 19.8f, 17.0f, 20.6f, 15.8f, 20.6f);
            doc.lineTo(6.2f, 20.6f);
            doc.cubicTo(5.0f, 20.6f, 4.2f, 19.8f, 4.2f, 18.6f);
            doc.lineTo(4.2f, 5.4f);
            doc.cubicTo(4.2f, 4.2f, 5.0f, 3.4f, 6.2f, 3.4f);
            doc.close();
            fold.moveTo(13.2f, 3.6f);
            fold.lineTo(13.2f, 8.0f);
            fold.lineTo(17.6f, 8.0f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(doc, strokePaint);
            c.drawPath(fold, strokePaint);
            c.drawLine(11f, 11.6f, 11f, 16.8f, strokePaint);
            c.drawLine(8.4f, 14.2f, 13.6f, 14.2f, strokePaint);
        }
    }

    private static final class DocIcon extends Icon {
        private final Path doc = new Path();
        private final Path fold = new Path();

        DocIcon(int color) {
            super(color, 1.8f);
            doc.moveTo(6.4f, 3.2f);
            doc.lineTo(13.4f, 3.2f);
            doc.lineTo(18f, 7.8f);
            doc.lineTo(18f, 18.6f);
            doc.cubicTo(18f, 19.8f, 17.2f, 20.8f, 16f, 20.8f);
            doc.lineTo(6.4f, 20.8f);
            doc.cubicTo(5.2f, 20.8f, 4.2f, 19.8f, 4.2f, 18.6f);
            doc.lineTo(4.2f, 5.4f);
            doc.cubicTo(4.2f, 4.2f, 5.2f, 3.2f, 6.4f, 3.2f);
            doc.close();
            fold.moveTo(13.4f, 3.4f);
            fold.lineTo(13.4f, 7.8f);
            fold.lineTo(17.8f, 7.8f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(doc, strokePaint);
            c.drawPath(fold, strokePaint);
        }
    }

    private static final class CodeIcon extends Icon {
        CodeIcon(int color) {
            super(color, 1.9f);
        }

        @Override
        void draw24(Canvas c) {
            Path p = new Path();
            p.moveTo(9.2f, 8.6f);
            p.lineTo(5.4f, 12.2f);
            p.lineTo(9.2f, 15.8f);
            c.drawPath(p, strokePaint);
            p.reset();
            p.moveTo(14.8f, 8.6f);
            p.lineTo(18.6f, 12.2f);
            p.lineTo(14.8f, 15.8f);
            c.drawPath(p, strokePaint);
            c.drawLine(13.2f, 6.6f, 10.8f, 17.6f, strokePaint);
        }
    }

    private static final class ImageIcon extends Icon {
        ImageIcon(int color) {
            super(color, 1.8f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawRoundRect(new RectF(3.6f, 5.0f, 20.4f, 19.0f), 2.2f, 2.2f, strokePaint);
            c.drawCircle(8.6f, 10.0f, 1.5f, fillPaint);
            Path p = new Path();
            p.moveTo(4.8f, 17.4f);
            p.lineTo(10.2f, 12.4f);
            p.lineTo(13.6f, 15.4f);
            p.lineTo(16.2f, 13.0f);
            p.lineTo(19.4f, 16.6f);
            c.drawPath(p, strokePaint);
        }
    }

    private static final class PencilIcon extends Icon {
        private final Path path = new Path();

        PencilIcon(int color) {
            super(color, 1.7f);
            path.moveTo(4.8f, 19.2f);
            path.lineTo(5.5f, 15.6f);
            path.lineTo(15.6f, 5.5f);
            path.lineTo(18.5f, 8.4f);
            path.lineTo(8.4f, 18.5f);
            path.close();
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(path, strokePaint);
            c.drawLine(13.4f, 7.7f, 16.3f, 10.6f, strokePaint);
        }
    }

    private static final class CopyIcon extends Icon {
        CopyIcon(int color) {
            super(color, 1.7f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawRoundRect(new RectF(8.6f, 3.8f, 19.8f, 15.0f), 2.0f, 2.0f, strokePaint);
            c.drawRoundRect(new RectF(4.2f, 9.0f, 15.4f, 20.2f), 2.0f, 2.0f, strokePaint);
        }
    }

    private static final class TrashIcon extends Icon {
        TrashIcon(int color) {
            super(color, 1.7f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawLine(4.4f, 7.0f, 19.6f, 7.0f, strokePaint);
            Path p = new Path();
            p.moveTo(9.4f, 7.0f);
            p.lineTo(9.4f, 5.4f);
            p.cubicTo(9.4f, 4.6f, 10.0f, 4.0f, 10.8f, 4.0f);
            p.lineTo(13.2f, 4.0f);
            p.cubicTo(14.0f, 4.0f, 14.6f, 4.6f, 14.6f, 5.4f);
            p.lineTo(14.6f, 7.0f);
            c.drawPath(p, strokePaint);
            p.reset();
            p.moveTo(6.4f, 7.0f);
            p.lineTo(7.0f, 18.6f);
            p.cubicTo(7.1f, 19.7f, 7.9f, 20.6f, 9.0f, 20.6f);
            p.lineTo(15.0f, 20.6f);
            p.cubicTo(16.1f, 20.6f, 16.9f, 19.7f, 17.0f, 18.6f);
            p.lineTo(17.6f, 7.0f);
            c.drawPath(p, strokePaint);
            c.drawLine(10.2f, 10.8f, 10.2f, 17.0f, strokePaint);
            c.drawLine(13.8f, 10.8f, 13.8f, 17.0f, strokePaint);
        }
    }

    private static final class ImportIcon extends Icon {
        private final Path tray = new Path();
        private final Path arrow = new Path();

        ImportIcon(int color) {
            super(color, 1.8f);
            tray.moveTo(4.2f, 15.0f);
            tray.lineTo(4.2f, 18.4f);
            tray.cubicTo(4.2f, 19.5f, 5.1f, 20.4f, 6.2f, 20.4f);
            tray.lineTo(17.8f, 20.4f);
            tray.cubicTo(18.9f, 20.4f, 19.8f, 19.5f, 19.8f, 18.4f);
            tray.lineTo(19.8f, 15.0f);
            arrow.moveTo(12f, 3.6f);
            arrow.lineTo(12f, 14.4f);
            arrow.moveTo(8.2f, 10.6f);
            arrow.lineTo(12f, 14.5f);
            arrow.lineTo(15.8f, 10.6f);
        }

        @Override
        void draw24(Canvas c) {
            c.drawPath(tray, strokePaint);
            c.drawPath(arrow, strokePaint);
        }
    }
}
