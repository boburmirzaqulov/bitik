package uz.bitik.muharrir;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

/** Native-side strings. The language is chosen in the web UI and stored here via the bridge. */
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
        S.put("player_error", new String[]{
                "Bu videoni telefon pleyeri oça olmadi. Video formati yoki kodeki (masalan, 4K HEVC) bu qurilmada qöllab-quvvatlanmasligi mumkin.",
                "Бу видеони телефон плейери оча олмади. Видео формати ёки кодеки (масалан, 4K HEVC) бу қурилмада қўллаб-қувватланмаслиги мумкин.",
                "Bul videonı telefon pleyeri asha almadı. Video formatı yamasa kodegi (mısalı, 4K HEVC) bul qurılmada qollap-quwatlanbawı múmkin.",
                "Плеер телефона не смог открыть это видео. Возможно, формат или кодек видео (например, 4K HEVC) не поддерживается этим устройством.",
                "The phone's player couldn't open this video. Its format or codec (for example, 4K HEVC) may not be supported on this device."});
    }

    private static int index(Context c) {
        String l = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("lang", "uz");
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

    static void setLang(Context c, String lang) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("lang", lang).apply();
    }
}
