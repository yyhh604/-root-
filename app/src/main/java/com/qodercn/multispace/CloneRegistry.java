package com.qodercn.multispace;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import org.json.JSONArray;
import org.json.JSONObject;

final class CloneRegistry {
    static final int MAX_CLONES = 50;
    static final String PREPARING = "PREPARING";
    static final String ACTIVE = "ACTIVE";
    static final String FAILED = "FAILED";
    static final String UNINSTALLED = "UNINSTALLED";
    static final String ORPHANED = "ORPHANED";
    static final String MODE_APK = "APK";
    static final String MODE_SHELL = "SHELL";
    static final String MODE_PROFILE = "PROFILE";
    static final String MODE_USER = "USER";
    static final String MODE_ENGINE = "ENGINE";

    interface InstalledCheck {
        boolean isInstalled(Record record) throws Exception;
    }

    private final File file;
    private final List<Record> records = new ArrayList<>();

    CloneRegistry(File file) {
        this.file = file;
        load();
    }

    static final class Record {
        int id;
        String sourcePackage;
        String clonePackage;
        String label;
        String status;
        String error;
        long createdAt;
        String mode;
        int userId;
        String systemUser;

        Record(int id, String sourcePackage, String clonePackage, String label, String status) {
            this.id = id;
            this.sourcePackage = sourcePackage;
            this.clonePackage = clonePackage;
            this.label = label;
            this.status = status;
            this.createdAt = System.currentTimeMillis();
            this.mode = MODE_APK;
            this.userId = 0;
        }

        boolean isSystem() {
            return MODE_PROFILE.equals(mode) || MODE_USER.equals(mode);
        }

        JSONObject toJson() throws Exception {
            return new JSONObject()
                    .put("id", id)
                    .put("sourcePackage", sourcePackage)
                    .put("clonePackage", clonePackage)
                    .put("label", label)
                    .put("status", status)
                    .put("error", error == null ? "" : error)
                    .put("createdAt", createdAt)
                    .put("mode", mode == null ? MODE_APK : mode)
                    .put("userId", userId)
                    .put("systemUser", systemUser == null ? "" : systemUser);
        }

        static Record fromJson(JSONObject json) {
            Record r = new Record(json.optInt("id"), json.optString("sourcePackage"),
                    json.optString("clonePackage"), json.optString("label"),
                    json.optString("status", FAILED));
            r.error = json.optString("error");
            r.createdAt = json.optLong("createdAt", System.currentTimeMillis());
            r.mode = json.optString("mode", MODE_APK);
            r.userId = json.optInt("userId", 0);
            r.systemUser = json.optString("systemUser", "");
            return r;
        }

        boolean occupiesSlot() {
            return PREPARING.equals(status) || ACTIVE.equals(status)
                    || ORPHANED.equals(status) || "UNKNOWN".equals(status);
        }
    }

    static final class LimitReachedException extends Exception {
        LimitReachedException() {
            super("已达到 50 个分身上限，请先卸载不再使用的分身");
        }
    }

    synchronized List<Record> snapshot() {
        List<Record> copy = new ArrayList<>();
        for (Record r : records) copy.add(copyRecord(r));
        return copy;
    }

    synchronized int occupiedCount() {
        int count = 0;
        for (Record r : records) if (r.occupiesSlot()) count++;
        return count;
    }

    synchronized void reconcile(InstalledCheck installed) {
        boolean changed = false;
        for (Record r : records) {
            if (!r.occupiesSlot()) continue;
            boolean present;
            try {
                present = installed.isInstalled(r);
            } catch (Exception ignored) {
                continue;
            }
            if (ORPHANED.equals(r.status)) {
                if (!present) {
                    r.status = UNINSTALLED;
                    r.error = null;
                    changed = true;
                }
            } else if (present && !ACTIVE.equals(r.status)) {
                r.status = ACTIVE;
                r.error = null;
                changed = true;
            } else if (!present) {
                r.status = UNINSTALLED;
                r.error = null;
                changed = true;
            }
        }
        if (changed) saveLocked();
    }

    synchronized void importDiscovered(List<CloneInventory.Discovered> discovered) {
        boolean changed = false;
        for (CloneInventory.Discovered item : discovered) {
            if ((!MODE_APK.equals(item.mode) && !MODE_SHELL.equals(item.mode))
                    || item.id < 1 || item.id > MAX_CLONES
                    || item.sourcePackage == null || item.sourcePackage.isEmpty()
                    || item.clonePackage == null || item.clonePackage.isEmpty()) continue;
            Record existing = findByClonePackageLocked(item.clonePackage);
            if (existing == null) {
                Record reusable = findByIdLocked(item.id);
                if (reusable != null) {
                    if (reusable.occupiesSlot()) continue;
                    existing = reusable;
                } else {
                    if (occupiedCount() >= MAX_CLONES) continue;
                    Record record = new Record(item.id, item.sourcePackage, item.clonePackage,
                            item.label == null ? item.clonePackage : item.label, ACTIVE);
                    record.mode = item.mode;
                    records.add(record);
                    changed = true;
                    continue;
                }
            }

            if (!item.clonePackage.equals(existing.clonePackage)) {
                existing.clonePackage = item.clonePackage;
                changed = true;
            }
            if (!item.sourcePackage.equals(existing.sourcePackage)) {
                existing.sourcePackage = item.sourcePackage;
                changed = true;
            }
            if (!item.mode.equals(existing.mode)) {
                existing.mode = item.mode;
                changed = true;
            }
            String label = item.label == null || item.label.isEmpty()
                    ? item.clonePackage : item.label;
            if (!label.equals(existing.label)
                    && (existing.label == null || existing.label.isEmpty()
                    || !label.equals(item.clonePackage))) {
                existing.label = label;
                changed = true;
            }
            if (!ACTIVE.equals(existing.status)) {
                existing.status = ACTIVE;
                changed = true;
            }
            if (existing.error != null) {
                existing.error = null;
                changed = true;
            }
        }
        if (changed) saveLocked();
    }

    synchronized Record reserve(String sourcePackage, String label, Predicate<String> installed)
            throws LimitReachedException {
        return reserveClone(sourcePackage, label, installed, MODE_APK);
    }

    synchronized Record reserveShell(String sourcePackage, String label, Predicate<String> installed)
            throws LimitReachedException {
        return reserveClone(sourcePackage, label, installed, MODE_SHELL);
    }

    private Record reserveClone(String sourcePackage, String label, Predicate<String> installed,
                                String mode) throws LimitReachedException {
        if (occupiedCount() >= MAX_CLONES) throw new LimitReachedException();
        for (int id = 1; id <= MAX_CLONES; id++) {
            boolean used = false;
            for (Record r : records) {
                if (r.id == id && r.occupiesSlot()) {
                    used = true;
                    break;
                }
            }
            if (used) continue;
            String clonePackage;
            try {
                clonePackage = ClonePackageName.create(sourcePackage, id);
            } catch (IllegalArgumentException first) {
                throw first;
            }
            if (installed.test(clonePackage)) continue;
            Record existing = findByIdLocked(id);
            if (existing != null) {
                existing.sourcePackage = sourcePackage;
                existing.clonePackage = clonePackage;
                existing.label = label;
                existing.status = PREPARING;
                existing.error = null;
                existing.mode = mode;
                existing.userId = 0;
                existing.systemUser = null;
                existing.createdAt = System.currentTimeMillis();
                saveLocked();
                return copyRecord(existing);
            }
            Record record = new Record(id, sourcePackage, clonePackage, label, PREPARING);
            record.mode = mode;
            records.add(record);
            saveLocked();
            return copyRecord(record);
        }
        throw new LimitReachedException();
    }

    synchronized Record reserveSystem(String sourcePackage, String label)
            throws LimitReachedException {
        if (occupiedCount() >= MAX_CLONES) throw new LimitReachedException();
        for (int id = 1; id <= MAX_CLONES; id++) {
            boolean used = false;
            for (Record r : records) {
                if (r.id == id && r.occupiesSlot()) {
                    used = true;
                    break;
                }
            }
            if (used) continue;
            Record existing = findByIdLocked(id);
            if (existing != null) {
                existing.sourcePackage = sourcePackage;
                existing.clonePackage = sourcePackage;
                existing.label = label;
                existing.status = PREPARING;
                existing.error = null;
                existing.mode = MODE_PROFILE;
                existing.userId = -1;
                existing.systemUser = null;
                existing.createdAt = System.currentTimeMillis();
                saveLocked();
                return copyRecord(existing);
            }
            Record record = new Record(id, sourcePackage, sourcePackage, label, PREPARING);
            record.mode = MODE_PROFILE;
            record.userId = -1;
            records.add(record);
            saveLocked();
            return copyRecord(record);
        }
        throw new LimitReachedException();
    }

    /** 木易引擎分身：应用内运行，槽位 id 即引擎内用户 id。 */
    synchronized Record reserveEngine(String sourcePackage, String label)
            throws LimitReachedException {
        if (occupiedCount() >= MAX_CLONES) throw new LimitReachedException();
        for (int id = 1; id <= MAX_CLONES; id++) {
            boolean used = false;
            for (Record r : records) {
                if (r.id == id && r.occupiesSlot()) {
                    used = true;
                    break;
                }
            }
            if (used) continue;
            Record existing = findByIdLocked(id);
            if (existing != null) {
                existing.sourcePackage = sourcePackage;
                existing.clonePackage = sourcePackage;
                existing.label = label;
                existing.status = PREPARING;
                existing.error = null;
                existing.mode = MODE_ENGINE;
                existing.userId = id;
                existing.systemUser = null;
                existing.createdAt = System.currentTimeMillis();
                saveLocked();
                return copyRecord(existing);
            }
            Record record = new Record(id, sourcePackage, sourcePackage, label, PREPARING);
            record.mode = MODE_ENGINE;
            record.userId = id;
            records.add(record);
            saveLocked();
            return copyRecord(record);
        }
        throw new LimitReachedException();
    }

    synchronized void setSystemUser(int id, int userId, String mode) {
        Record r = findByIdLocked(id);
        if (r != null) {
            r.userId = userId;
            r.mode = mode;
            saveLocked();
        }
    }

    synchronized void setSystemUserName(int id, String systemUser) {
        Record r = findByIdLocked(id);
        if (r != null) {
            r.systemUser = systemUser;
            saveLocked();
        }
    }

    synchronized void markActive(int id) {
        markActive(id, null);
    }

    synchronized void markActive(int id, String label) {
        Record r = findByIdLocked(id);
        if (r != null) {
            r.status = ACTIVE;
            if (label != null) r.label = label;
            r.error = null;
            saveLocked();
        }
    }

    synchronized void markFailed(int id, String error) {
        Record r = findByIdLocked(id);
        if (r != null) {
            r.status = FAILED;
            r.error = error == null ? "未知错误" : error;
            saveLocked();
        }
    }

    synchronized void markOrphaned(int id, int userId, String mode, String error) {
        Record r = findByIdLocked(id);
        if (r != null) {
            r.status = ORPHANED;
            r.userId = userId;
            r.mode = mode;
            r.error = error == null ? "系统用户清理失败，请重试删除" : error;
            saveLocked();
        }
    }

    synchronized void markUninstalled(String clonePackage) {
        Record r = findByClonePackageLocked(clonePackage);
        if (r != null) markUninstalled(r.id);
    }

    synchronized void markUninstalled(int id) {
        Record r = findByIdLocked(id);
        if (r != null) {
            r.status = UNINSTALLED;
            r.error = null;
            saveLocked();
        }
    }

    private Record findByIdLocked(int id) {
        for (Record r : records) if (r.id == id) return r;
        return null;
    }

    private Record findByClonePackageLocked(String clonePackage) {
        for (Record r : records) {
            if ((MODE_APK.equals(r.mode) || MODE_SHELL.equals(r.mode))
                    && r.clonePackage != null && r.clonePackage.equals(clonePackage)) return r;
        }
        return null;
    }

    private static Record copyRecord(Record r) {
        Record copy = new Record(r.id, r.sourcePackage, r.clonePackage, r.label, r.status);
        copy.error = r.error;
        copy.createdAt = r.createdAt;
        copy.mode = r.mode;
        copy.userId = r.userId;
        copy.systemUser = r.systemUser;
        return copy;
    }

    private void load() {
        if (!file.exists()) return;
        List<Record> loaded = new ArrayList<>();
        boolean invalid = false;
        try {
            String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
            JSONArray array = new JSONArray(text);
            for (int i = 0; i < array.length(); i++) {
                try {
                    Record record = Record.fromJson(array.getJSONObject(i));
                    boolean validMode = MODE_APK.equals(record.mode)
                            || MODE_SHELL.equals(record.mode)
                            || MODE_PROFILE.equals(record.mode) || MODE_USER.equals(record.mode)
                            || MODE_ENGINE.equals(record.mode);
                    boolean duplicate = false;
                    for (Record existing : loaded) if (existing.id == record.id) duplicate = true;
                    if (record.id >= 1 && record.id <= MAX_CLONES
                            && record.sourcePackage != null && !record.sourcePackage.isEmpty()
                            && record.clonePackage != null && !record.clonePackage.isEmpty()
                            && validMode && !duplicate) {
                        loaded.add(record);
                    } else {
                        invalid = true;
                    }
                } catch (Exception ignored) {
                    invalid = true;
                }
            }
            records.clear();
            records.addAll(loaded);
            if (invalid) backupCorrupt("clones.json.partial");
        } catch (Exception error) {
            records.clear();
            backupCorrupt("clones.json.corrupt");
        }
    }

    private void backupCorrupt(String name) {
        try {
            Files.copy(file.toPath(), new File(file.getParentFile(), name).toPath(),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ignored) {
            // Valid in-memory records can still be saved by the next registry update.
        }
    }

    private void saveLocked() {
        File parent = file.getParentFile();
        if (parent != null && !parent.exists() && !parent.mkdirs()) return;
        File temp = new File(file.getParentFile(), file.getName() + ".tmp");
        try (FileOutputStream stream = new FileOutputStream(temp);
             OutputStreamWriter writer = new OutputStreamWriter(stream, StandardCharsets.UTF_8)) {
            JSONArray array = new JSONArray();
            for (Record r : records) array.put(r.toJson());
            writer.write(array.toString(2));
            writer.flush();
            stream.getFD().sync();
        } catch (Exception error) {
            temp.delete();
            throw new IllegalStateException("无法持久化分身记录：" + error.getMessage(), error);
        }
        try {
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException atomicUnsupported) {
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception error) {
                temp.delete();
                throw new IllegalStateException("无法持久化分身记录：" + error.getMessage(), error);
            }
        } catch (Exception error) {
            temp.delete();
            throw new IllegalStateException("无法持久化分身记录：" + error.getMessage(), error);
        }
    }
}
