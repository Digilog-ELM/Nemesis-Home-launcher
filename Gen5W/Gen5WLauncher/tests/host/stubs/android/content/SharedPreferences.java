package android.content;

/** Host-test stub: only what the launcher model package uses. */
public interface SharedPreferences {
    int getInt(String key, int defValue);

    String getString(String key, String defValue);

    Editor edit();

    interface Editor {
        Editor putInt(String key, int value);

        Editor putString(String key, String value);

        Editor remove(String key);

        void apply();

        boolean commit();
    }
}
