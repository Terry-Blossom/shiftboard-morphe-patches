package app.terryblossom.shiftboard.extension;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runtime part of the ShiftBoard CSV export patch.
 *
 * Adds a "シフト履歴をCSVエクスポート" row to the Settings screen and writes,
 * with the same yyyyMMdd_HHmmss timestamp, to Downloads/ShiftBoard/:
 * - shiftboard_shifts_yyyyMMdd_HHmmss.csv     (locally stored shifts: transactions.db / TS_SHIFT_DATA)
 * - shiftboard_workplaces_yyyyMMdd_HHmmss.csv (workplaces: shop.db / WorkPlace, plus salary settings
 *   read from the in-memory GroupDto list of ShiftboardApplication)
 */
public final class ShiftboardCsvExportPatch {

    private static final String TAG = "shiftboard_csv_export_row";
    private static final AtomicBoolean EXPORT_IN_PROGRESS = new AtomicBoolean(false);
    private static final String SHIFT_URI = "content://jp.co.recruit.shiftboard.ds.transaction/TS_SHIFT_DATA";
    private static final String EXPORT_DIR_NAME = "ShiftBoard";
    private static final String ROW_LABEL = "シフト履歴をCSVエクスポート";

    // 勤務先マスタ: shop.db (version 3) / WorkPlace テーブル。
    // 列は WorkPlace.createTableSchema() と WorkPlace.getContentValues() で確認した実カラム
    // (_id, work_place_id, color_id, status, name, quit_flg)。
    private static final String WORKPLACE_URI = "content://jp.co.recruit.shiftboard.ds.shop/WorkPlace";
    private static final String[] WORKPLACE_COLUMNS = {
        "_id",
        "work_place_id",
        "color_id",
        "status",
        "name",
        "quit_flg"
    };
    private static final String WORKPLACE_HEADER =
            "shop_id,shop_name,base_hourly_rate,night_premium_percent,transport_allowance,pay_period_close_day,color_argb,group_name";
    private static final String GROUP_DTO_CLASS = "jp.co.recruit.shiftboard.dto.ws.group.GroupDto";

    private static final String[] COLUMNS = {
        "_id",
        "START_TIME",
        "END_TIME",
        "START_TIME_AFTER_CHANGE",
        "END_TIME_AFTER_CHANGE",
        "SFT_NAME",
        "GROUP_NAME",
        "SHOP_NAME",
        "MEMO",
        "STATUS",
        "SFT_BREAK_TIME",
        "SFT_NIGHT_BREAK_TIME",
        "DAILY_SALARY",
        "NIGHTSALARY",
        "TRANSP",
        "ALLOWANCE",
        "SB_DEL_FLG"
    };

    private ShiftboardCsvExportPatch() {
    }

    /** Called from the patched PrivateSettingActivity.onCreate, right after setContentView(). */
    public static void install(Activity activity) {
        if (activity == null) {
            return;
        }
        try {
            int licenseId = activity.getResources().getIdentifier(
                    "activity_private_setting_license_layout", "id", activity.getPackageName());
            if (licenseId == 0) {
                return;
            }
            View licenseRow = activity.findViewById(licenseId);
            if (licenseRow == null) {
                return;
            }
            ViewParent parent = licenseRow.getParent();
            if (!(parent instanceof ViewGroup)) {
                return;
            }
            ViewGroup container = (ViewGroup) parent;
            if (container.findViewWithTag(TAG) != null) {
                return;
            }

            int insertAt = container.indexOfChild(licenseRow) + 1;

            if (insertAt < container.getChildCount()) {
                View dividerTemplate = container.getChildAt(insertAt);
                ViewGroup.LayoutParams templateLp = dividerTemplate.getLayoutParams();
                if (templateLp != null && templateLp.height > 0) {
                    View divider = new View(activity);
                    divider.setLayoutParams(new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT, templateLp.height));
                    Drawable background = dividerTemplate.getBackground();
                    if (background != null && background.getConstantState() != null) {
                        divider.setBackground(background.getConstantState().newDrawable());
                    }
                    container.addView(divider, insertAt);
                    insertAt++;
                }
            }

            container.addView(createRow(activity, licenseRow), insertAt);
        } catch (Throwable ignored) {
            // Never crash the Settings screen if the layout differs in another app version.
        }
    }

    private static View createRow(final Activity activity, View licenseRow) {
        LinearLayout row = new LinearLayout(activity);
        row.setTag(TAG);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        int padding = dp(activity, 12);
        row.setPadding(padding, 0, padding, 0);
        row.setMinimumHeight(dp(activity, 55));
        row.setClickable(true);
        row.setFocusable(true);

        TypedValue typedValue = new TypedValue();
        if (activity.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, typedValue, true)) {
            row.setBackgroundResource(typedValue.resourceId);
        }

        TextView label = new TextView(activity);
        label.setText(ROW_LABEL);
        TextView template = findFirstTextView(licenseRow);
        if (template != null) {
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX, template.getTextSize());
            label.setTextColor(template.getTextColors());
            label.setTypeface(template.getTypeface());
            label.setIncludeFontPadding(template.getIncludeFontPadding());
        }
        label.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(label);

        row.setContentDescription(ROW_LABEL);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View view) {
                exportAsync(activity);
            }
        });
        return row;
    }

    private static TextView findFirstTextView(View root) {
        if (root instanceof TextView) {
            return (TextView) root;
        }
        if (root instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) root;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView found = findFirstTextView(group.getChildAt(i));
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static int dp(Context context, int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }

    private static void exportAsync(Activity activity) {
        final Context appContext = activity.getApplicationContext();
        if (!EXPORT_IN_PROGRESS.compareAndSet(false, true)) {
            Toast.makeText(appContext, "エクスポート処理を実行中です", Toast.LENGTH_SHORT).show();
            return;
        }
        boolean started = false;
        try {
            Toast.makeText(appContext, "シフト履歴と勤務先をCSVに書き出しています…", Toast.LENGTH_SHORT).show();
            Thread worker = new Thread(new Runnable() {
                @Override
                public void run() {
                    try {
                        final String message = writeCsv(appContext);
                        toastOnUi(appContext, message);
                    } catch (final Throwable t) {
                        toastOnUi(appContext, "CSVエクスポートに失敗しました: " + describe(t));
                    } finally {
                        EXPORT_IN_PROGRESS.set(false);
                    }
                }
            }, "shiftboard-csv-export");
            worker.start();
            started = true;
        } finally {
            if (!started) {
                EXPORT_IN_PROGRESS.set(false);
            }
        }
    }

    private static void toastOnUi(final Context appContext, final String message) {
        new Handler(Looper.getMainLooper()).post(new Runnable() {
            @Override
            public void run() {
                Toast.makeText(appContext, message, Toast.LENGTH_LONG).show();
            }
        });
    }

    /**
     * 同じタイムスタンプ yyyyMMdd_HHmmss で、シフト CSV と勤務先 CSV を Downloads/ShiftBoard/ に書き出す。
     *
     * シフト CSV の失敗は IOException として投げる（呼び出し側が失敗トーストを出す）。
     * 勤務先 CSV はテーブルが空でも 0 件として成功扱い、取得・書き出しに失敗してもシフト CSV は
     * そのまま保存し、トーストに勤務先側のエラー要旨を含める（クラッシュさせない）。
     */
    private static String writeCsv(Context context) throws IOException {
        String timestamp = new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(new Date());
        String shiftFileName = "shiftboard_shifts_" + timestamp + ".csv";
        String workplaceFileName = "shiftboard_workplaces_" + timestamp + ".csv";

        String shiftError = null;
        int shiftCount = 0;
        try {
            CsvData shifts = buildCsv(context);
            writeBytes(context, shiftFileName, shifts.csv.getBytes(StandardCharsets.UTF_8));
            shiftCount = shifts.rows;
        } catch (Throwable t) {
            shiftError = describe(t);
        }

        String workplaceError = null;
        int workplaceCount = 0;
        try {
            CsvData workplaces = buildWorkplaceCsv(context);
            writeBytes(context, workplaceFileName, workplaces.csv.getBytes(StandardCharsets.UTF_8));
            workplaceCount = workplaces.rows;
        } catch (Throwable t) {
            workplaceError = describe(t);
        }

        if (shiftError != null) {
            StringBuilder failure = new StringBuilder("シフトCSVの出力に失敗しました: ").append(shiftError);
            if (workplaceError != null) {
                failure.append(" / 勤務先CSVも出力できませんでした: ").append(workplaceError);
            } else {
                failure.append("（勤務先CSVは").append(workplaceCount).append("件で保存済み）");
            }
            throw new IOException(failure.toString());
        }

        StringBuilder message = new StringBuilder("CSVを保存しました: シフト").append(shiftCount).append("件 / ");
        if (workplaceError != null) {
            message.append("勤務先CSVは取得できませんでした（").append(workplaceError).append("）");
        } else {
            message.append("勤務先").append(workplaceCount).append("件 (Downloads/")
                    .append(EXPORT_DIR_NAME).append("/)");
        }
        return message.toString();
    }

    private static String describe(Throwable t) {
        String detail = t.getMessage();
        if (detail == null || detail.trim().isEmpty()) {
            detail = t.getClass().getSimpleName();
        }
        return detail;
    }

    /** 生成した CSV 本文と、データ行数（ヘッダー・空行を除く）。 */
    private static final class CsvData {
        final String csv;
        final int rows;

        CsvData(String csv, int rows) {
            this.csv = csv;
            this.rows = rows;
        }
    }

    /** 勤務先 1 件分の給与設定。取得できない列は空文字（OpenShiftBoard 側は空欄を「既存値維持／既定値」と扱う）。 */
    private static final class WorkplaceSettings {
        String baseHourlyRate = "";
        String nightPremiumPercent = "";
        String transportAllowance = "";
        String payPeriodCloseDay = "";
        String groupName = "";
    }

    /**
     * 勤務先の給与設定（時給・深夜割増率・交通費・締め日・グループ名）は WorkPlace テーブルではなく、
     * アプリが API から取得して ShiftboardApplication の静的フィールドに保持している GroupDto にある。
     * ここではその ArrayList&lt;GroupDto&gt; を静的フィールドの型（List）と要素のクラス名から探し、
     * 公開 getter で値を読む。取得できなければ空の Map を返し、勤務先 CSV は shop_id / shop_name だけになる。
     */
    private static Map<String, WorkplaceSettings> loadWorkplaceSettings(Context context) {
        Map<String, WorkplaceSettings> settings = new HashMap<>();
        for (Object dto : findGroupDtoList(context)) {
            try {
                WorkplaceSettings ws = new WorkplaceSettings();
                String groupId = invokeString(dto, "getGroupId");
                String shopNm = invokeString(dto, "getShopNm");
                String groupNm = invokeString(dto, "getGroupNm");
                if (groupNm != null) {
                    ws.groupName = groupNm.trim();
                }

                // 基本時給: 給与区分が時給（isSalaryHour）のときだけ salary を時給として採用する。
                // 日給・月給の金額を時給として書き込まないよう、それ以外は空欄にする。
                if (invokeBoolean(dto, "isSalaryHour")) {
                    Integer salary = parseWholeNumber(invokeString(dto, "getSalary"));
                    if (salary != null && salary >= 0) {
                        ws.baseHourlyRate = String.valueOf(salary);
                    }
                }
                // 深夜割増率（%）: 0〜100 の整数のときだけ採用する。
                Integer night = parseWholeNumber(invokeString(dto, "getNightSalary"));
                if (night != null && night >= 0 && night <= 100) {
                    ws.nightPremiumPercent = String.valueOf(night);
                }
                Integer transp = parseWholeNumber(invokeString(dto, "getTransp"));
                if (transp != null && transp >= 0) {
                    ws.transportAllowance = String.valueOf(transp);
                }
                // 締め日: 1〜31 の整数のときだけ採用する（それ以外の表現は空欄）。
                Integer closeDay = parseWholeNumber(invokeString(dto, "getCutOffDate"));
                if (closeDay != null && closeDay >= 1 && closeDay <= 31) {
                    ws.payPeriodCloseDay = String.valueOf(closeDay);
                }

                if (groupId != null && !groupId.trim().isEmpty()) {
                    settings.put(groupId.trim(), ws);
                }
                if (shopNm != null && !shopNm.trim().isEmpty() && !settings.containsKey(shopNm.trim())) {
                    settings.put(shopNm.trim(), ws);
                }
            } catch (Throwable ignored) {
                // 1 件の GroupDto が読めなくても、他の勤務先の出力は継続する。
            }
        }
        return settings;
    }

    private static List<?> findGroupDtoList(Context context) {
        try {
            Context appContext = context.getApplicationContext();
            Class<?> appClass = appContext != null
                    ? appContext.getClass()
                    : Class.forName("jp.co.recruit.shiftboard.ShiftboardApplication");
            List<?> fallback = null;
            for (Field field : appClass.getDeclaredFields()) {
                if (!Modifier.isStatic(field.getModifiers()) || !List.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(null);
                    if (!(value instanceof List)) {
                        continue;
                    }
                    List<?> list = (List<?>) value;
                    if (list.isEmpty()) {
                        continue;
                    }
                    Object first = list.get(0);
                    if (first != null && GROUP_DTO_CLASS.equals(first.getClass().getName())) {
                        return list;
                    }
                    if (fallback == null) {
                        fallback = list;
                    }
                } catch (Throwable ignored) {
                }
            }
            return fallback;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static String invokeString(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            Object value = method.invoke(target);
            return value == null ? null : String.valueOf(value);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static boolean invokeBoolean(Object target, String methodName) {
        try {
            Method method = target.getClass().getMethod(methodName);
            Object value = method.invoke(target);
            return value instanceof Boolean && (Boolean) value;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** 整数文字列だけを受け付ける（小数・記号・空欄は null）。 */
    private static Integer parseWholeNumber(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static String writeBytes(Context context, String fileName, byte[] bytes) throws IOException {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, fileName);
            values.put(MediaStore.MediaColumns.MIME_TYPE, "text/csv");
            values.put(MediaStore.MediaColumns.RELATIVE_PATH,
                    Environment.DIRECTORY_DOWNLOADS + "/" + EXPORT_DIR_NAME);
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            ContentResolver resolver = context.getContentResolver();
            Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
            if (uri == null) {
                throw new IOException("保存先を作成できませんでした");
            }
            try {
                try (OutputStream out = resolver.openOutputStream(uri)) {
                    if (out == null) {
                        throw new IOException("ファイルを開けませんでした");
                    }
                    out.write(bytes);
                    out.flush();
                }
                ContentValues clear = new ContentValues();
                clear.put(MediaStore.MediaColumns.IS_PENDING, 0);
                resolver.update(uri, clear, null, null);
            } catch (Throwable t) {
                try {
                    resolver.delete(uri, null, null);
                } catch (Throwable ignored) {
                }
                if (t instanceof IOException) {
                    throw (IOException) t;
                }
                if (t instanceof RuntimeException) {
                    throw (RuntimeException) t;
                }
                if (t instanceof Error) {
                    throw (Error) t;
                }
                throw new IOException(describe(t), t);
            }
            return "CSVを保存しました: Downloads/" + EXPORT_DIR_NAME + "/" + fileName;
        }

        // Android 9 (API 28): no MediaStore.Downloads yet.
        File baseDir;
        if (context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE)
                == PackageManager.PERMISSION_GRANTED) {
            baseDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
        } else {
            baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
            if (baseDir == null) {
                baseDir = context.getFilesDir();
            }
        }
        if (baseDir == null) {
            throw new IOException("保存先ディレクトリを取得できませんでした");
        }
        File dir = new File(baseDir, EXPORT_DIR_NAME);
        if (!dir.exists() && !dir.mkdirs()) {
            throw new IOException("フォルダを作成できませんでした: " + dir.getAbsolutePath());
        }
        File file = new File(dir, fileName);
        FileOutputStream fos = null;
        try {
            fos = new FileOutputStream(file);
            fos.write(bytes);
            fos.flush();
        } finally {
            if (fos != null) {
                try { fos.close(); } catch (IOException ignored) {}
            }
        }
        return "CSVを保存しました: " + file.getAbsolutePath();
    }

    /**
     * 勤務先 CSV（shiftboard_workplaces_*.csv）。UTF-8 BOM あり・CRLF・RFC 4180 エスケープ。
     *
     * 行は shop.db の WorkPlace テーブル（content://jp.co.recruit.shiftboard.ds.shop/WorkPlace）。
     * - shop_id   : work_place_id（GroupDto.groupId と同一）
     * - shop_name : name（GroupDto.shopNm と同一）
     * - base_hourly_rate / night_premium_percent / transport_allowance / pay_period_close_day / group_name
     *   : GroupDto の salary（時給区分のときのみ）/ nightSalary / transp / cutOffDate / groupNm
     * - color_argb: 空欄（WorkPlace.color_id は ARGB ではなくシフトボード独自のカラー区分コードのため）
     *
     * テーブルが空なら見出し行だけの CSV を返す。取得失敗は IOException として呼び出し側で処理する。
     */
    private static CsvData buildWorkplaceCsv(Context context) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append(WORKPLACE_HEADER).append("\r\n");

        Map<String, WorkplaceSettings> settings = loadWorkplaceSettings(context);
        Cursor cursor = null;
        int rows = 0;
        try {
            cursor = context.getContentResolver().query(
                    Uri.parse(WORKPLACE_URI), WORKPLACE_COLUMNS, null, null, "_id ASC");
            if (cursor == null) {
                throw new IOException("勤務先データを読み込めませんでした");
            }
            int iWorkPlaceId = cursor.getColumnIndex("work_place_id");
            int iName = cursor.getColumnIndex("name");
            if (iWorkPlaceId < 0 && iName < 0) {
                throw new IOException("勤務先テーブルの列が見つかりませんでした");
            }

            while (cursor.moveToNext()) {
                String shopId = columnString(cursor, iWorkPlaceId).trim();
                String shopName = columnString(cursor, iName).trim();
                if (shopId.isEmpty() && shopName.isEmpty()) {
                    continue;
                }
                WorkplaceSettings ws = settings.get(shopId);
                if (ws == null) {
                    ws = settings.get(shopName);
                }
                sb.append(csv(shopId)).append(',');
                sb.append(csvText(shopName)).append(',');
                sb.append(csv(ws != null ? ws.baseHourlyRate : "")).append(',');
                sb.append(csv(ws != null ? ws.nightPremiumPercent : "")).append(',');
                sb.append(csv(ws != null ? ws.transportAllowance : "")).append(',');
                sb.append(csv(ws != null ? ws.payPeriodCloseDay : "")).append(',');
                sb.append(','); // color_argb は空欄
                sb.append(csvText(ws != null ? ws.groupName : ""));
                sb.append("\r\n");
                rows++;
            }
        } finally {
            if (cursor != null) {
                cursor.close();
            }
        }
        return new CsvData(sb.toString(), rows);
    }

    private static String columnString(Cursor cursor, int index) {
        if (index < 0 || cursor.isNull(index)) {
            return "";
        }
        String value = cursor.getString(index);
        return value == null ? "" : value;
    }

    private static CsvData buildCsv(Context context) throws IOException {
        StringBuilder sb = new StringBuilder();
        sb.append('\uFEFF');
        sb.append("日付,開始,終了,休憩(分),深夜休憩(分),職場,グループ,シフト名,ステータス,日給,深夜手当,交通費,手当,メモ\r\n");

        Cursor cursor = context.getContentResolver().query(
                Uri.parse(SHIFT_URI), COLUMNS, null, null, "START_TIME ASC, _id ASC");
        if (cursor == null) {
            throw new IOException("シフトデータを読み込めませんでした");
        }
        int rows = 0;
        try {
            int iStart = cursor.getColumnIndexOrThrow("START_TIME");
            int iEnd = cursor.getColumnIndexOrThrow("END_TIME");
            int iStartAfter = cursor.getColumnIndexOrThrow("START_TIME_AFTER_CHANGE");
            int iEndAfter = cursor.getColumnIndexOrThrow("END_TIME_AFTER_CHANGE");
            int iSftName = cursor.getColumnIndexOrThrow("SFT_NAME");
            int iGroupName = cursor.getColumnIndexOrThrow("GROUP_NAME");
            int iShopName = cursor.getColumnIndexOrThrow("SHOP_NAME");
            int iMemo = cursor.getColumnIndexOrThrow("MEMO");
            int iStatus = cursor.getColumnIndexOrThrow("STATUS");
            int iBreak = cursor.getColumnIndexOrThrow("SFT_BREAK_TIME");
            int iNightBreak = cursor.getColumnIndexOrThrow("SFT_NIGHT_BREAK_TIME");
            int iDailySalary = cursor.getColumnIndexOrThrow("DAILY_SALARY");
            int iNightSalary = cursor.getColumnIndexOrThrow("NIGHTSALARY");
            int iTransp = cursor.getColumnIndexOrThrow("TRANSP");
            int iAllowance = cursor.getColumnIndexOrThrow("ALLOWANCE");
            int iDeleted = cursor.getColumnIndexOrThrow("SB_DEL_FLG");

            while (cursor.moveToNext()) {
                if ("1".equals(cursor.getString(iDeleted))) {
                    continue;
                }
                String status = cursor.getString(iStatus);
                if (!isExportableStatus(status)) {
                    continue;
                }
                String start = preferNonEmpty(cursor.getString(iStartAfter), cursor.getString(iStart));
                String end = preferNonEmpty(cursor.getString(iEndAfter), cursor.getString(iEnd));

                sb.append(csv(datePart(start))).append(',');
                sb.append(csv(timePart(start))).append(',');
                sb.append(csv(timePart(end))).append(',');
                sb.append(csv(cursor.getString(iBreak))).append(',');
                sb.append(csv(cursor.getString(iNightBreak))).append(',');
                sb.append(csvText(cursor.getString(iShopName))).append(',');
                sb.append(csvText(cursor.getString(iGroupName))).append(',');
                sb.append(csvText(cursor.getString(iSftName))).append(',');
                sb.append(csv(statusLabel(status))).append(',');
                sb.append(csv(cursor.getString(iDailySalary))).append(',');
                sb.append(csv(cursor.getString(iNightSalary))).append(',');
                sb.append(csv(cursor.getString(iTransp))).append(',');
                sb.append(csv(cursor.getString(iAllowance))).append(',');
                sb.append(csvText(cursor.getString(iMemo)));
                sb.append("\r\n");
                rows++;
            }
        } finally {
            cursor.close();
        }
        return new CsvData(sb.toString(), rows);
    }

    private static String preferNonEmpty(String preferred, String fallback) {
        if (preferred != null && !preferred.trim().isEmpty()) {
            return preferred;
        }
        return fallback;
    }

    private static String datePart(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 10 && trimmed.charAt(4) == '-') {
            return trimmed.substring(0, 10);
        }
        return "";
    }

    private static String timePart(String value) {
        if (value == null) {
            return "";
        }
        String trimmed = value.trim();
        if (trimmed.length() >= 16 && trimmed.charAt(4) == '-') {
            return trimmed.substring(11, 16);
        }
        if (trimmed.length() == 5 && trimmed.charAt(2) == ':') {
            return trimmed;
        }
        return trimmed;
    }

    private static boolean isExportableStatus(String status) {
        if (status == null || status.isEmpty()) {
            return false;
        }
        // 00 NOTSET and 04..09 HOPE_* are unsubmitted requests, not shifts.
        switch (status) {
            case "00":
            case "04":
            case "05":
            case "06":
            case "07":
            case "08":
            case "09":
                return false;
            default:
                return true;
        }
    }

    private static String statusLabel(String status) {
        if (status == null) {
            return "";
        }
        switch (status) {
            case "01":
                return "通常";
            case "02":
                return "単発";
            case "03":
                return "カレンダー";
            case "10":
                return "確定";
            case "11":
                return "時間変更の申請中";
            case "12":
                return "交代の申請中";
            case "13":
                return "欠勤の申請中";
            case "14":
                return "時間変更依頼";
            case "15":
                return "出勤依頼";
            case "16":
                return "連携解除";
            case "17":
                return "確定休日";
            default:
                return status;
        }
    }

    static String csv(String value) {
        return csv(value, false);
    }

    static String csvText(String value) {
        return csv(value, true);
    }

    private static String csv(String value, boolean sanitizeFormula) {
        if (value == null) {
            return "";
        }
        String normalized = value;
        if (sanitizeFormula && isFormulaTrigger(normalized)) {
            normalized = "'" + normalized;
        }
        boolean needsQuote = normalized.indexOf(',') >= 0
                || normalized.indexOf('"') >= 0
                || normalized.indexOf('\n') >= 0
                || normalized.indexOf('\r') >= 0;
        if (!needsQuote) {
            return normalized;
        }
        return '"' + normalized.replace("\"", "\"\"") + '"';
    }

    private static boolean isFormulaTrigger(String value) {
        if (value.isEmpty()) {
            return false;
        }
        char first = value.charAt(0);
        return first == '='
                || first == '+'
                || first == '-'
                || first == '@'
                || first == '\t'
                || first == '\r';
    }
}
