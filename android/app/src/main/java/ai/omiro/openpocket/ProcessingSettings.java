package ai.omiro.openpocket;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.database.Cursor;
import android.text.InputFilter;
import android.view.View;
import android.widget.*;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.Observer;
import androidx.work.WorkInfo;
import androidx.work.WorkManager;
import java.io.File;
import java.util.List;
import org.json.JSONObject;

final class ProcessingSettings {
    private final MainActivity activity;
    private final Store store;
    private final ProviderBook book;

    ProcessingSettings(MainActivity activity, Store store) {
        this.activity = activity;
        this.store = store;
        book = new ProviderBook(activity, store);
    }

    private LinearLayout form() {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(activity.dp(20), activity.dp(8), activity.dp(20), activity.dp(12));
        return form;
    }

    private void label(LinearLayout form, String value) {
        TextView label = new TextView(activity);
        label.setText(value);
        label.setTextSize(15);
        form.addView(label);
    }

    private AlertDialog dialog(String title, LinearLayout form, String positive, Runnable save) {
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog.Builder builder = new AlertDialog.Builder(activity).setTitle(title).setView(scroll)
            .setNegativeButton("Cancel", null);
        if (positive != null) builder.setPositiveButton(positive, null);
        AlertDialog dialog = builder.create();
        dialog.show();
        if (positive != null) dialog.getButton(-1).setOnClickListener(v -> {
            try {
                save.run();
                dialog.dismiss();
                activity.refreshScreen();
            } catch (IllegalArgumentException e) {
                activity.toast(e.getMessage());
            } catch (RuntimeException e) {
                activity.toast("Could not save settings. Try again.");
            }
        });
        return dialog;
    }

    private Spinner select(LinearLayout form, String title, List<?> values, int selected) {
        TextView caption = new TextView(activity);
        caption.setText(title);
        form.addView(caption);
        Spinner spinner = new Spinner(activity);
        spinner.setId(View.generateViewId());
        caption.setLabelFor(spinner.getId());
        spinner.setAdapter(new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, values));
        spinner.setSelection(Math.max(0, selected));
        spinner.setMinimumHeight(activity.dp(48));
        form.addView(spinner);
        return spinner;
    }

    void setup() {
        if (!book.needsSetup()) return;
        LinearLayout form = form();
        label(form, "Record with Pocket or this phone. Choose where to turn speech into text.");
        Button local = activity.button("Use this phone", () -> {});
        activity.primary(local);
        form.addView(local);
        label(form, "Your audio stays here. Download the 57 MiB speech model once from Hugging Face, then use it offline.");
        Button api = activity.button("Use a Whisper API", () -> {});
        form.addView(api);
        label(form, "Send audio to a service you choose. You’ll need its web address.");
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog welcome = new AlertDialog.Builder(activity).setTitle("Set up transcription").setView(scroll)
            .setNegativeButton("Maybe later", (d,w) -> book.finishSetup()).create();
        welcome.setCancelable(false);
        welcome.show();
        local.setOnClickListener(v -> {
            try {
                var catalog = WhisperModels.load(activity);
                var model = catalog.variants.get(catalog.selection(""));
                book.save(null, localConfig("On this phone", model.id, false), true);
                ModelDownloadWorker.enqueue(activity, model.id);
                welcome.dismiss();
                activity.refreshScreen();
                activity.toast("Model download queued. You can record now.");
            } catch (Exception e) { activity.toast("Could not set up transcription. Try again."); }
        });
        api.setOnClickListener(v -> {
            welcome.dismiss();
            edit(null, false, true);
        });
    }

    private static JSONObject localConfig(String name, String model, boolean gpu) throws Exception {
        return new JSONObject().put("name",name).put("local",true).put("model",model).put("gpu",gpu);
    }

    void settings(LinearLayout card) {
        try {
            List<ProviderBook.Choice> choices = book.choices();
            label(card, choices.isEmpty() ? "Choose where recordings become text." :
                "New recordings use the default. Queued recordings keep their settings.");
            for (ProviderBook.Choice choice : choices) {
                LinearLayout row = new LinearLayout(activity);
                row.setGravity(android.view.Gravity.CENTER_VERTICAL);
                RadioButton radio = new RadioButton(activity);
                radio.setText(choice.name() + (choice.active() ? " · Default" : ""));
                radio.setChecked(choice.active());
                radio.setMinHeight(activity.dp(48));
                radio.setOnClickListener(v -> {
                    try { if (!choice.active()) book.select(choice,store.processingProfile()!=null); }
                    catch (Exception e) { activity.toast("Could not change the default"); }
                    activity.refreshScreen();
                });
                row.addView(radio,new LinearLayout.LayoutParams(0,-2,1));
                Button change = activity.button("Edit", () -> edit(choice, choice.config().optBoolean("local"), false));
                change.setContentDescription("Edit " + choice.name());
                row.addView(change,new LinearLayout.LayoutParams(-2,-2));
                card.addView(row);
                if (choice.active() && choice.config().optBoolean("local"))
                    modelStatus(card, choice.config().optString("model"));
            }
            card.addView(activity.button("Add provider", () -> new AlertDialog.Builder(activity)
                .setTitle("Where should audio be transcribed?").setItems(new String[]{"On this phone","Whisper API"},
                (d,i) -> edit(null,i==0,false)).show()));
            card.addView(activity.settingRow("Names and common phrases", this::phrases));
            card.addView(activity.settingRow("Send transcripts · " + book.options().optString("agent","None"), this::routing));
            card.addView(activity.settingRow("Agent instructions", this::agentInstructions));
            for (ProviderBook.Choice choice : choices) if (choice.active()) {
                Switch automatic = new Switch(activity);
                automatic.setText("Transcribe new recordings");
                automatic.setMinHeight(activity.dp(48));
                automatic.setChecked(store.processingProfile()!=null);
                automatic.setOnCheckedChangeListener((v,on) -> {
                    try { if(on) book.select(choice,true); else book.pause(); }
                    catch(Exception e){activity.toast("Could not change automatic transcription");}
                    activity.refreshScreen();
                });
                card.addView(automatic);
            }
        } catch (Exception e) { label(card, "Saved transcription settings could not be read."); }
    }

    private void modelStatus(LinearLayout card, String id) throws Exception {
        var model = WhisperModels.load(activity).require(id);
        Button status = activity.button("", () -> ModelDownloadWorker.enqueue(activity, id));
        card.addView(status);
        LiveData<List<WorkInfo>> work = WorkManager.getInstance(activity).getWorkInfosForUniqueWorkLiveData("download:"+id);
        Observer<List<WorkInfo>> update = list -> {
            boolean ready = new File(activity.getFilesDir(),id+".bin").length()==model.bytes;
            WorkInfo info = list == null || list.isEmpty() ? null : list.get(0);
            if (list!=null) for (WorkInfo entry : list) if (!entry.getState().isFinished()) info=entry;
            boolean queued = info!=null && !info.getState().isFinished();
            String text = ready ? "Ready offline" : queued ? (info.getState()==WorkInfo.State.RUNNING ?
                "Downloading · "+info.getProgress().getInt("percent",0)+"%" : "Waiting for download") :
                info!=null && info.getState()==WorkInfo.State.FAILED ? "Retry download" : "Download model";
            status.setText(text+" · "+model);
            status.setEnabled(!ready && !queued);
            if (ready || queued) status.setBackgroundColor(android.graphics.Color.TRANSPARENT);
            status.setGravity(android.view.Gravity.START | android.view.Gravity.CENTER_VERTICAL);
        };
        update.onChanged(null);
        status.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            public void onViewAttachedToWindow(View v) { work.observeForever(update); }
            public void onViewDetachedFromWindow(View v) { work.removeObserver(update); }
        });
        if (status.isAttachedToWindow()) work.observeForever(update);
    }

    private void edit(ProviderBook.Choice choice, boolean local, boolean onboarding) {
        try {
            JSONObject old = choice==null ? new JSONObject() : choice.config();
            LinearLayout form = form();
            label(form, local ? "Audio stays on this phone. Model files come from Hugging Face and are checked before use." :
                "This service receives your audio and any spelling hints. Use a hosted or self-hosted Whisper-compatible API.");
            EditText name = activity.field(form,"Provider name",choice==null ? (local?"On this phone":"Whisper API") : choice.name(),false);
            var catalog = WhisperModels.load(activity);
            Spinner variant = local ? select(form,"Speech model",catalog.variants,catalog.selection(old.optString("model"))) : null;
            Spinner processor = local ? select(form,"Run on",List.of("CPU · recommended","GPU when available · Vulkan"),old.optBoolean("gpu")?1:0) : null;
            EditText url = local ? null : activity.field(form,"Transcription endpoint",old.optString("whisperUrl"),false);
            if (url!=null) url.setHint("https://example.org/v1/audio/transcriptions");
            EditText model = local ? null : activity.field(form,"API model",old.optString("remoteModel",old.optString("model","whisper-1")),false);
            EditText token = local ? null : activity.field(form,"API key (optional)",old.optString("whisperToken"),true);
            CheckBox use = new CheckBox(activity);
            use.setText("Use by default for new recordings");
            boolean first = book.choices().isEmpty();
            use.setChecked(first || (choice!=null && choice.active()));
            use.setEnabled(!first && (choice==null || !choice.active()));
            if (!onboarding) form.addView(use);
            AlertDialog editor = dialog(local?"On this phone":"Whisper API",form,local?"Save and download":"Save",() -> {
                String title = name.getText().toString().trim();
                if (title.isEmpty()) throw new IllegalArgumentException("Enter a name for this provider.");
                try {
                    JSONObject config;
                    if (local) {
                        var selected = (WhisperModels.Variant)variant.getSelectedItem();
                        config = localConfig(title, selected.id, processor.getSelectedItemPosition()==1);
                    } else {
                        String endpoint = endpoint(url);
                        String remoteModel=model.getText().toString().trim();
                        if (remoteModel.isEmpty()) throw new IllegalArgumentException("Enter the model name your API expects.");
                        config=new JSONObject().put("name",title).put("local",false).put("whisperUrl",endpoint)
                            .put("model",remoteModel).put("remoteModel",remoteModel).put("whisperToken",token.getText().toString().trim());
                    }
                    book.save(choice==null?null:choice.id(),config,use.isChecked()||onboarding);
                    if(local)ModelDownloadWorker.enqueue(activity, config.getString("model"));
                } catch (IllegalArgumentException e) { throw e; }
                catch (Exception e) { throw new IllegalStateException(e); }
            });
            if(onboarding)editor.setOnDismissListener(d -> { if(!activity.isFinishing() && book.needsSetup())setup(); });
            if(choice!=null && !choice.active())form.addView(activity.button("Remove provider", () ->
                new AlertDialog.Builder(activity).setTitle("Remove " + choice.name() + "?")
                    .setMessage("Queued recordings will finish with their saved settings.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Remove",(d,w)->{
                        book.remove(choice.id()); editor.dismiss(); activity.refreshScreen();
                    }).show()));
        } catch (Exception e) { activity.toast("Could not open provider settings"); }
    }

    private String endpoint(EditText field) {
        try { return AgentApi.validUrl(field.getText().toString()); }
        catch (Exception e) { throw new IllegalArgumentException("Enter the full HTTPS endpoint."); }
    }

    private void phrases() {
        try {
            JSONObject options=book.options();
            LinearLayout form=form();
            label(form,"Add names, places or phrases you use often to help with spelling. With an API, these hints go to that service with your audio.");
            EditText input=activity.field(form,"Spelling hints",options.optString("phrases"),false);
            input.setSingleLine(false);
            input.setMaxLines(6);
            input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(800)});
            input.setHint("e.g. Mira, Lake Wānaka, field notes");
            dialog("Names and common phrases",form,"Save",()->{
                try { options.put("phrases",input.getText().toString().trim()); book.saveOptions(options); }
                catch(Exception e){throw new IllegalStateException(e);}
            });
        } catch(Exception e){activity.toast("Could not read spelling hints");}
    }

    private EditText noteInput(LinearLayout form,String caption,String value,String example) {
        EditText input=activity.field(form,caption,value,false);
        input.setSingleLine(false);
        input.setMinLines(2);
        input.setMaxLines(6);
        input.getLayoutParams().height=LinearLayout.LayoutParams.WRAP_CONTENT;
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(2400)});
        input.setHint(example);
        return input;
    }

    private void agentInstructions() {
        try {
            JSONObject options=book.options();
            LinearLayout form=form();
            label(form,"These instructions go to your agent with each new recording you send.");
            EditText input=noteInput(form,"General instructions (optional)",options.optString("agentInstructions"),
                "List decisions and next steps. Keep the original language.");
            CheckBox review=new CheckBox(activity);
            review.setText("Review before sending");
            review.setChecked(options.optBoolean("reviewBeforeSend"));
            form.addView(review);
            label(form,"Hold new transcripts in Library until you add any context and tap Send to agent.");
            dialog("Agent instructions",form,"Save",()->{
                try {
                    options.put("agentInstructions",input.getText().toString().trim());
                    options.put("reviewBeforeSend",review.isChecked());
                    book.saveOptions(options);
                } catch(Exception e){throw new IllegalStateException(e);}
            });
        } catch(Exception e){activity.toast("Could not read agent instructions");}
    }

    private void recordingNote(Recording recording, TextView preview) {
        LinearLayout form=form();
        label(form,"This note stays with the recording. Your agent receives the version saved when sending begins. Later edits stay on this phone.");
        EditText input=noteInput(form,"Context (optional)",store.recordingContext(recording.id),
            "What was this meeting about? What should the agent focus on?");
        dialog("Recording context",form,"Save",()->{
            String value=input.getText().toString().trim();
            store.saveRecordingContext(recording.id,value);
            preview.setText(value);
            preview.setVisibility(value.isEmpty()?View.GONE:View.VISIBLE);
        });
    }

    private static final String MUSE_WORKFLOW =
        "Give each transcript a short title, summarize it, and list any next steps.";
    private static final String MUSE_MESSAGE =
        "Help me connect Open Pocket so you can process my new transcripts automatically.\n\n"
        + MUSE_WORKFLOW + " Use my agent_instructions and recording_context when present.\n\n"
        + "Open Pocket sends an HTTPS POST with JSON including transcript, recording_id and created_at. "
        + "Use a private receiver you can read, accept each recording_id once, and return a 2xx response after accepting it. "
        + "Give me the connection address and tell me where to copy its bearer key if needed. "
        + "If I need to connect another service first, walk me through it.";

    private LinearLayout museSetup() {
        LinearLayout steps=new LinearLayout(activity);
        steps.setOrientation(LinearLayout.VERTICAL);
        label(steps,"1. Paste this request into your Muse chat");
        TextView example=new TextView(activity);
        example.setText("“"+MUSE_WORKFLOW+"”");
        example.setPadding(0,activity.dp(6),0,activity.dp(4));
        steps.addView(example);
        label(steps,"You can edit the request in Muse before sending it to fit your workflow.");
        steps.addView(activity.button("Copy setup message",()->{
            ClipboardManager clipboard=activity.getSystemService(ClipboardManager.class);
            clipboard.setPrimaryClip(ClipData.newPlainText("Open Pocket setup",MUSE_MESSAGE));
        }));
        label(steps,"2. Paste the address Muse helps you set up below, add the key if needed, and tap Save.");
        return steps;
    }

    private void routing() {
        try {
            JSONObject options=book.options();
            LinearLayout form=form();
            label(form,"Keep transcripts here, or send the finished text to your agent.");
            List<String> agents=List.of("None","Hermes","Grok Bot","Muse","Generic webhook");
            Spinner agent=select(form,"Destination",agents,agents.indexOf(options.optString("agent")));
            LinearLayout fields=new LinearLayout(activity);
            fields.setOrientation(LinearLayout.VERTICAL);
            form.addView(fields);
            Button guide=activity.settingRow("Setup guide",()->AgentSetupGuide.show(activity,(String)agent.getSelectedItem()));
            fields.addView(guide);
            LinearLayout muse=museSetup();
            fields.addView(muse);
            EditText url=activity.field(fields,"Webhook endpoint",options.optString("agentUrl"),false);
            EditText token=activity.field(fields,"Signing secret or API key",options.optString("agentToken"),true);
            TextView addressLabel=(TextView)fields.getChildAt(fields.indexOfChild(url)-1);
            TextView keyLabel=(TextView)fields.getChildAt(fields.indexOfChild(token)-1);
            agent.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){
                private String previous=options.optString("agent","None");
                public void onItemSelected(AdapterView<?> p,View v,int i,long id){
                    String kind=agents.get(i);
                    if(!previous.equals(kind)){
                        boolean saved=options.optString("agent").equals(kind);
                        url.setText(saved?options.optString("agentUrl"):"");
                        token.setText(saved?options.optString("agentToken"):"");
                    }
                    previous=kind;
                    fields.setVisibility(i==0?View.GONE:View.VISIBLE);
                    boolean isMuse=kind.equals("Muse");
                    guide.setVisibility(isMuse?View.GONE:View.VISIBLE);
                    muse.setVisibility(isMuse?View.VISIBLE:View.GONE);
                    addressLabel.setText(isMuse?"Connection address":"Webhook endpoint");
                    guide.setText(kind+" setup guide");
                    keyLabel.setText(kind.equals("Hermes")?"Signing secret":kind.equals("Grok Bot")?"API key":"API key (if required)");
                }
                public void onNothingSelected(AdapterView<?> p){}
            });
            dialog("Send transcripts",form,"Save",()->{
                String kind=(String)agent.getSelectedItem();
                String target=kind.equals("None")?"":endpoint(url);
                String key=kind.equals("None")?"":token.getText().toString().trim();
                if ((kind.equals("Hermes")||kind.equals("Grok Bot")) && key.isEmpty())
                    throw new IllegalArgumentException("Enter the key for this destination.");
                try { options.put("agent",kind).put("agentUrl",target).put("agentToken",key); book.saveOptions(options); }
                catch(Exception e){throw new IllegalStateException(e);}
            });
        } catch(Exception e){activity.toast("Could not read the transcript destination");}
    }
    void details(LinearLayout view,Recording recording){
        TextView preview=new TextView(activity);
        String note=store.recordingContext(recording.id);
        preview.setText(note);
        preview.setVisibility(note.isEmpty()?View.GONE:View.VISIBLE);
        view.addView(activity.settingRow("Recording context",()->recordingNote(recording,preview)));
        view.addView(preview);
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT transcript,error,stage FROM processing WHERE id=?",new String[]{recording.id})){
            if(c.moveToFirst()){
                label(view,store.processingStatus(recording.id));
                if("review".equals(c.getString(2))) action(view,"Send to agent",()->{
                    store.beginAgentDelivery(recording.id,"review");
                    ProcessingWorker.queueReviewed(activity,recording.id);
                });
                if(!c.getString(0).isEmpty()){
                    TextView transcript=new TextView(activity);transcript.setText(c.getString(0));transcript.setTextIsSelectable(true);view.addView(transcript);
                }
                if(!c.isNull(1))action(view,"Retry processing",()->{
                    store.getWritableDatabase().execSQL("UPDATE processing SET error=NULL WHERE id=?",new Object[]{recording.id});store.scheduleProcessing();
                });
            } else if(recording.localPath!=null && (recording.destinationId==null||recording.state.equals("delivered"))){
                try {
                    var choices = book.choices();
                    if (!choices.isEmpty()) view.addView(activity.button("Transcribe with…", () ->
                        new AlertDialog.Builder(activity).setTitle("Choose a provider")
                            .setItems(choices.stream().map(choice->choice.name()+(choice.active()?" · Default":"")).toArray(String[]::new),
                                (d,index)->{
                                    try { book.enroll(recording.id,choices.get(index)); activity.toast("Transcription queued"); }
                                    catch(Exception e){activity.toast("Could not queue transcription");}
                                }).show()));
                } catch(Exception e){label(view,"Saved providers are unavailable.");}
            }
        }
    }
    private void action(LinearLayout view,String name,Runnable run){
        Button button=new Button(activity);button.setText(name);button.setOnClickListener(v->{run.run();button.setEnabled(false);button.setText("Queued");});view.addView(button);
    }
}
