package ai.omiro.openpocket;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.json.JSONObject;

/** Editable provider choices point to immutable, encrypted worker snapshots. */
final class ProviderBook {
    static final String PAIRED_MUSE = "Paired Muse";
    private final Context context;
    private final Store store;
    private final SecureStore secrets;

    ProviderBook(Context context, Store store) {
        this.context = context;
        this.store = store;
        secrets = new SecureStore(context);
    }

    static void create(SQLiteDatabase db, boolean upgrading) {
        db.execSQL("CREATE TABLE providers(id TEXT PRIMARY KEY,revision TEXT NOT NULL)");
        db.execSQL("CREATE TABLE provider_settings(id INTEGER PRIMARY KEY CHECK(id=1),active TEXT,options TEXT,setup INTEGER NOT NULL)");
        db.execSQL("INSERT INTO providers SELECT profile,profile FROM processing_config");
        db.execSQL("INSERT INTO provider_settings SELECT 1,profile,profile,1 FROM processing_config");
        db.execSQL("INSERT OR IGNORE INTO provider_settings(id,setup) VALUES(1,?)", new Object[]{upgrading ? 1 : 0});
    }

    boolean needsSetup() {
        return android.database.DatabaseUtils.longForQuery(store.getReadableDatabase(),
            "SELECT setup FROM provider_settings", null) == 0;
    }

    void finishSetup() {
        store.getWritableDatabase().execSQL("UPDATE provider_settings SET setup=1");
    }

    record Choice(String id, JSONObject config, boolean active) {
        String name() {
            return config.optString("name", config.optBoolean("local") ? "On this phone" : "Whisper API");
        }
    }

    List<Choice> choices() throws Exception {
        List<Choice> choices = new ArrayList<>();
        try (Cursor c = store.getReadableDatabase().rawQuery(
                "SELECT p.id,p.revision,p.id IS s.active FROM providers p CROSS JOIN provider_settings s ORDER BY p.rowid", null)) {
            while (c.moveToNext()) choices.add(new Choice(c.getString(0), read(c.getString(1)), c.getInt(2) != 0));
        }
        return choices;
    }

    private JSONObject read(String revision) throws Exception {
        return new JSONObject(secrets.get("processing:" + revision));
    }

    JSONObject options() throws Exception {
        try (Cursor c = store.getReadableDatabase().rawQuery("SELECT options FROM provider_settings", null)) {
            c.moveToFirst();
            JSONObject old = c.isNull(0) ? new JSONObject() : read(c.getString(0));
            JSONObject options = new JSONObject();
            for (String key : List.of("agent","agentUrl","agentToken","museIdentity","phrases","agentInstructions"))
                options.put(key, old.optString(key, key.equals("agent") ? "None" : ""));
            if ("Muse".equals(options.optString("agent")))
                options.put("agent","None").put("agentUrl","").put("agentToken","");
            options.put("reviewBeforeSend",old.optBoolean("reviewBeforeSend"));
            return options;
        }
    }

    void useVerifiedMuseIfUnset() throws Exception {
        if (android.database.DatabaseUtils.longForQuery(store.getReadableDatabase(),
                "SELECT count(*) FROM provider_settings WHERE options IS NULL",null)==0) return;
        String identity = MuseTranscript.verifiedIdentity(context);
        if (identity != null) saveOptions(options().put("agent",PAIRED_MUSE).put("museIdentity",identity));
    }

    private String snapshot(JSONObject config) throws Exception {
        String revision = UUID.randomUUID().toString();
        secrets.put("processing:" + revision, config.toString());
        return revision;
    }

    private String jobSnapshot(JSONObject config, JSONObject options) throws Exception {
        JSONObject combined = new JSONObject(config.toString());
        for (var keys = options.keys(); keys.hasNext();) {
            String key = keys.next();
            combined.put(key, options.get(key));
        }
        return snapshot(combined);
    }

    JSONObject recordingOptions(String id) throws Exception {
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT profile FROM processing WHERE id=?",new String[]{id})){
            if(!c.moveToFirst())throw new IllegalStateException();
            return read(c.getString(0));
        }
    }

    boolean routeExisting(String id,JSONObject route) throws Exception {
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try(Cursor row=db.rawQuery("SELECT profile,stage FROM processing WHERE id=? AND ((stage='done' AND coalesce(progress,'')!='Transcript delivered') OR (stage='route' AND error IS NOT NULL))",new String[]{id})){
            if(!row.moveToFirst())return false;
            JSONObject combined=new JSONObject(route.toString());
            JSONObject original=read(row.getString(0));
            combined.remove("uploadFormat");
            combined.remove("uploadSeconds"); // Missing on legacy jobs means 30 seconds.
            for(String key:List.of("local","model","gpu","whisperUrl","whisperToken","phrases","uploadSeconds","uploadFormat")){
                if(original.has(key))combined.put(key,original.get(key));
            }
            db.execSQL("UPDATE processing SET profile=?,error=NULL WHERE id=?",new Object[]{snapshot(combined),id});
            store.beginAgentDelivery(id,row.getString(1));
            db.setTransactionSuccessful();
            return true;
        }finally{db.endTransaction();}
    }

    boolean hasTranscriptionProfile(String id) throws Exception {
        try(Cursor row=store.getReadableDatabase().rawQuery("SELECT profile FROM processing WHERE id=?",new String[]{id})){
            return row.moveToFirst() && read(row.getString(0)).has("local");
        }
    }

    void rerunWith(String id,Choice choice) throws Exception {
        store.rerunTranscription(id,jobSnapshot(choice.config(),options()));
    }

    void restoreForTranscription(Recording recording) throws Exception {
        Choice provider=choices().stream().filter(Choice::active).findFirst().orElseThrow();
        String profile=jobSnapshot(provider.config(),options().put("agent","None"));
        SQLiteDatabase db=store.getWritableDatabase();
        db.beginTransaction();
        try{
            db.execSQL("INSERT OR IGNORE INTO processing(id,profile) VALUES(?,?)",new Object[]{recording.id,profile});
            db.execSQL("UPDATE processing SET stage='transcribe',profile=?,rerun_draft='',draft_ends=NULL,chunks=0,error=NULL,progress=NULL WHERE id=? AND stage IN ('done','review','audio_removed')",new Object[]{profile,recording.id});
            db.execSQL("UPDATE recordings SET state='pending',error=NULL WHERE id=? AND on_pocket=1 AND local_path IS NULL",new Object[]{recording.id});
            db.setTransactionSuccessful();
        }finally{db.endTransaction();}
    }
    void enroll(String recording, Choice choice) throws Exception {
        store.getWritableDatabase().execSQL("INSERT OR IGNORE INTO processing(id,profile) VALUES(?,?)",
            new Object[]{recording,jobSnapshot(choice.config(),options())});
        store.scheduleProcessing();
    }

    private void bind(SQLiteDatabase db, String id, JSONObject config, JSONObject options, boolean enabled) throws Exception {
        if (enabled) db.execSQL("INSERT OR REPLACE INTO processing_config VALUES(1,?)", new Object[]{jobSnapshot(config,options)});
        db.execSQL("UPDATE provider_settings SET active=?,setup=1", new Object[]{id});
    }

    void save(String existingId, JSONObject config, boolean makeDefault) throws Exception {
        String id = existingId == null ? UUID.randomUUID().toString() : existingId;
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("INSERT INTO providers(id,revision) VALUES(?,?) ON CONFLICT(id) DO UPDATE SET revision=excluded.revision",
                new Object[]{id, snapshot(config)});
            boolean first = existingId == null && android.database.DatabaseUtils.longForQuery(db,"SELECT count(*) FROM providers",null)==1;
            if (makeDefault || first) bind(db, id, config, options(), first || store.processingProfile()!=null);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void select(Choice choice, boolean enabled) throws Exception {
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            bind(db, choice.id(), choice.config(), options(), enabled);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void saveOptions(JSONObject options) throws Exception {
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            db.execSQL("UPDATE provider_settings SET options=?", new Object[]{snapshot(options)});
            for (Choice c : choices()) if (c.active()) bind(db, c.id(), c.config(), options, store.processingProfile()!=null);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    void remove(String id) {
        store.getWritableDatabase().delete("providers","id=? AND id IS NOT (SELECT active FROM provider_settings)",new String[]{id});
    }

    void pause() {
        SQLiteDatabase db = store.getWritableDatabase();
        db.beginTransaction();
        try {
            db.delete("processing_config", null, null);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }
}
