package uz.bitik.muharrir;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import uz.bitik.i18n.Lang;
import uz.bitik.i18n.Words;

/** Native-side strings. Their language is not a choice of its own: StoreHost writes here what Lang.pick made of the user's. */
final class I18n {
    private I18n() { }

    private static final String PREFS = "bitik";
    private static final Map<String, String[]> S = new HashMap<>();
    // order: uz, uzc, kaa, ru, en
    static {
        S.put("pick_none", new String[]{"Fayl tanlaş oynasi topilmadi", "Файл танлаш ойнаси топилмади", "Fayl tańlaw aynası tabılmadı", "Не найдено окно выбора файла", "No file picker found"});
        S.put("share", new String[]{"Ulaşiş", "Улашиш", "Bólisiw", "Поделиться", "Share"});
        S.put("share_fail", new String[]{"Ulaşib bölmadi", "Улашиб бўлмади", "Bólisiw múmkin bolmadı", "Не удалось поделиться", "Couldn't share the file"});
        S.put("open_with", new String[]{"Boşqa ilovada oçiş", "Бошқа иловада очиш", "Basqa qosımshada ashıw", "Открыть в другом приложении", "Open in another app"});
        S.put("no_app", new String[]{"Bu faylni oçadigan ilova topilmadi", "Бу файлни очадиган илова топилмади", "Bul fayldı ashatuǵın qosımsha tabılmadı", "Нет приложения, которое может открыть этот файл", "No app can open this file"});
        S.put("save_fail", new String[]{"Saqlaş oynasini oçib bölmadi", "Сақлаш ойнасини очиб бўлмади", "Saqlaw aynasın ashıw múmkin bolmadı", "Не удалось открыть окно сохранения", "Couldn't open the save dialog"});
        S.put("link_title", new String[]{"Havola oçilsinmi?", "Ҳавола очилсинми?", "Silteme ashılsın ba?", "Открыть ссылку?", "Open this link?"});
        S.put("link_note", new String[]{"Havola Bitikdan taşqarida, boşqa ilovada oçiladi. Tanimagan manzilingizni oçmang.", "Ҳавола Bitikдан ташқарида, бошқа иловада очилади. Танимаган манзилингизни очманг.", "Silteme Bitikten tısqarıda, basqa qosımshada ashıladı. Tanımaǵan mánzildi ashpań.", "Ссылка откроется в другом приложении, вне Bitik. Не открывайте незнакомые адреса.", "The link opens in another app, outside Bitik. Don't open addresses you don't recognise."});
        S.put("link_open", new String[]{"Oçiş", "Очиш", "Ashıw", "Открыть", "Open"});
        S.put("cancel", new String[]{"Bekor qiliş", "Бекор қилиш", "Biykarlaw", "Отмена", "Cancel"});
        S.put("render_gone", new String[]{"Bu faylni oçib bölmadi: u juda katta yoki buzilgan.", "Бу файлни очиб бўлмади: у жуда катта ёки бузилган.", "Bul fayldı ashıw múmkin bolmadı: ol júdá úlken yamasa buzılǵan.", "Не удалось открыть файл: он слишком большой или повреждён.", "Couldn't open this file: it is too large or damaged."});
        S.put("no_webview", new String[]{
                "Hozir oçib bölmadi: telefonda «Android System WebView» yöq yoki yangilanmoqda. Birozdan keyin qayta urinib köring.",
                "Ҳозир очиб бўлмади: телефонда «Android System WebView» йўқ ёки янгиланмоқда. Бироздан кейин қайта уриниб кўринг.",
                "Házir ashıw múmkin bolmadı: telefonda «Android System WebView» joq yamasa jańalanıp atır. Birazdan keyin qayta urınıp kóriń.",
                "Сейчас открыть не получилось: на телефоне нет «Android System WebView» или он обновляется. Попробуйте чуть позже.",
                "Couldn't open this now: “Android System WebView” is missing on the phone or being updated. Try again in a little while."});
        S.put("player_error", new String[]{
                "Bu videoni telefon pleyeri oça olmadi. Video formati yoki kodeki (masalan, 4K HEVC) bu qurilmada qöllab-quvvatlanmasligi mumkin.",
                "Бу видеони телефон плейери оча олмади. Видео формати ёки кодеки (масалан, 4K HEVC) бу қурилмада қўллаб-қувватланмаслиги мумкин.",
                "Bul videonı telefon pleyeri asha almadı. Video formatı yamasa kodegi (mısalı, 4K HEVC) bul qurılmada qollap-quwatlanbawı múmkin.",
                "Плеер телефона не смог открыть это видео. Возможно, формат или кодек видео (например, 4K HEVC) не поддерживается этим устройством.",
                "The phone's player couldn't open this video. Its format or codec (for example, 4K HEVC) may not be supported on this device."});
    }

    private static int index(Context c) {
        String l = lang(c);
        switch (l) {
            case "uzc": return 1;
            case "kaa": return 2;
            case "ru": return 3;
            case "en": return 4;
            default: return 0;
        }
    }

    static String t(Context c, String key) {
        String[] v = S.get(key);
        return v == null ? key : v[index(c)];
    }

    /** A text that the dictionary of the pages has (web/i18n-dict.js), by its key. */
    static String word(Context c, String key) {
        Lang l = Lang.Companion.ofCode(lang(c));
        return Words.INSTANCE.t(key, l == null ? Lang.UZ : l, Collections.emptyMap());
    }

    /** The language in effect, as the code of Lang. */
    static String lang(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", "uz");
    }

    static boolean hasLang(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).contains("lang");
    }

    static void setLang(Context c, String lang) {
        SharedPreferences p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        if (!lang.equals(p.getString("lang", ""))) p.edit().putString("lang", lang).apply();
    }
}
