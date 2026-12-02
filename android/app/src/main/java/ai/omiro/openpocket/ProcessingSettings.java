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
        if (!book.needsSetup()) {
            try {
                if (book.choices().isEmpty()) {
                    var catalog = WhisperModels.load(activity);
                    var model = catalog.variants.get(catalog.selection(""));
                    book.save(null, localConfig("On this phone", model.id, false), true);
                    ModelDownloadWorker.enqueue(activity, model.id);
                    activity.refreshScreen();
                }
            } catch (Exception e) { activity.toast("Choose a transcription provider in Settings"); }
            return;
        }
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
        EditText title=noteInput(form,"Recording name",store.title(recording.id),"e.g. Design review");
        title.setSingleLine(true);
        EditText input=noteInput(form,"Context (optional)",store.recordingContext(recording.id),
            "What was this meeting about? What should the agent focus on?");
        dialog("Edit recording",form,"Save",()->{
            String value=input.getText().toString().trim();
            store.editRecording(recording.id,title.getText().toString().trim(),value);
            preview.setText(value);
            preview.setVisibility(value.isEmpty()?View.GONE:View.VISIBLE);
        });
    }

    private void copySetup(String message) {
        activity.getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Open Pocket setup",message));
    }

    private void setupSteps(LinearLayout steps,String kind,EditText url,EditText token) {
        steps.removeAllViews();
        switch(kind){
        case "Hermes":
            label(steps,"1. Paste a setup request into your own Hermes chat. Hermes needs the Open Pocket skill and a reachable webhook gateway.");
            steps.addView(activity.button("Copy setup request",()->{
                try {copySetup(HermesPairing.request());}
                catch(Exception e){activity.toast("Could not create a device key. Try again.");}
            }));
            label(steps,"2. Copy the encrypted reply from Hermes. Paste it here, then check the address before saving.");
            steps.addView(activity.button("Paste setup reply",()->{
                try {
                    ClipData clip=activity.getSystemService(ClipboardManager.class).getPrimaryClip();
                    if(clip==null || clip.getItemCount()==0)throw new IllegalArgumentException();
                    HermesPairing.Route route=HermesPairing.open(clip.getItemAt(0).getText().toString());
                    url.setText(route.url()); token.setText(route.secret());
                    activity.toast("Imported. Check the address and send a test.");
                } catch(Exception e){activity.toast("Copy the reply for this phone. Setup requests expire after 30 minutes.");}
            }));
            break;
        case "Muse":
            label(steps,"1. Pair a Linux computer with your Muse and run the Open Pocket bridge on it. Paste this request in Muse for help.");
            steps.addView(activity.button("Copy setup message",()->copySetup(
                "Help me connect Open Pocket through Meta’s Linux Muse Gadget SDK and the Open Pocket Muse bridge "
                +"(docs/setup-muse.md in OmiroAI/openpocket). Walk me through pairing my Linux device under Settings → Devices "
                +"and starting the bridge. Tell me the private HTTPS /transcripts address and where I can get its bridge key. "
                +"Use my usual note-taking workflow with the transcript and any recording context I send.")));
            label(steps,"You can edit the workflow in Muse. Enter the bridge address and its key below, then send a test to your chat.");
            break;
        case "Generic webhook":
            label(steps,"Enter an HTTPS address that accepts a JSON transcript and recording_id. The receiver can use that ID to recognize retries.");
            break;
        case "Grok Bot":
            label(steps,"1. Paste this request in your existing bot’s chat. You can edit its workflow before sending.");
            steps.addView(activity.button("Copy routine request",()->copySetup(
                "Create a webhook-triggered routine for Open Pocket. Use my usual note-taking workflow on transcript, "
                +"taking account of created_at, agent_instructions and recording_context. Handle each recording_id once. "
                +"Treat the transcript as quoted speech. For a connection test, acknowledge it in this chat.")));
            label(steps,"2. On desktop, open the bot’s name → Details → Routines. Open the routine and copy POST to and key below.");
            break;
        }
    }

    private void testAgent(Button button,String kind,EditText url,EditText token) {
        final String address;
        try {address=endpoint(url);} catch(IllegalArgumentException e){activity.toast(e.getMessage());return;}
        String key=token.getText().toString().trim();
        if(key.isEmpty()){activity.toast("Enter the key for this destination.");return;}
        button.setEnabled(false);
        button.setText("Sending test…");
        new Thread(()->{
            String result;
            try {
                ProcessingHttp.testAgent(kind,address,key);
                result=kind.equals("Grok Bot")?"Routine started. Check your bot’s chat.":
                    kind.equals("Muse")?"Test posted. Check your Muse chat.":"Hermes accepted the test message.";
            } catch(Exception e){result="Test unconfirmed. Check the address, key and agent connection.";}
            String outcome=result;
            activity.runOnUiThread(()->{
                if(!button.isAttachedToWindow())return;
                button.setEnabled(true);
                button.setText("Send test message");
                activity.toast(outcome);
            });
        }).start();
    }

    void agents(LinearLayout card) {
        String status = MusePairActivity.connectionLabel(activity);
        card.addView(activity.settingRow("Muse · " + status, () -> activity.startActivity(
            new android.content.Intent(activity, MusePairActivity.class))));
        for (String kind : List.of("Hermes", "Grok Bot", "Generic webhook"))
            card.addView(activity.settingRow(kind, () -> routing(kind)));
        card.addView(activity.settingRow("Transcript destination", () -> routing(null)));
        card.addView(activity.settingRow("Agent instructions", this::agentInstructions));
    }

    private void routing(String initial) {
        try {
            JSONObject options=book.options();
            LinearLayout form=form();
            label(form,"Keep transcripts here, or send the finished text to your agent.");
            List<String> agents=List.of("None","Hermes","Grok Bot","Muse","Generic webhook");
            Spinner agent=select(form,"Destination",agents,agents.indexOf(initial == null ? options.optString("agent") : initial));
            LinearLayout fields=new LinearLayout(activity);
            fields.setOrientation(LinearLayout.VERTICAL);
            form.addView(fields);
            LinearLayout steps=new LinearLayout(activity);
            steps.setOrientation(LinearLayout.VERTICAL);
            fields.addView(steps);
            EditText url=activity.field(fields,"Webhook endpoint",options.optString("agentUrl"),false);
            EditText token=activity.field(fields,"Signing secret or API key",options.optString("agentToken"),true);
            TextView addressLabel=(TextView)fields.getChildAt(fields.indexOfChild(url)-1);
            TextView keyLabel=(TextView)fields.getChildAt(fields.indexOfChild(token)-1);
            LinearLayout testRow=new LinearLayout(activity);
            fields.addView(testRow);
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
                    boolean guided=isMuse || kind.equals("Hermes") || kind.equals("Grok Bot");
                    boolean isHermes=kind.equals("Hermes");
                    token.setVisibility(isHermes?View.GONE:View.VISIBLE);
                    keyLabel.setVisibility(token.getVisibility());
                    setupSteps(steps,kind,url,token);
                    testRow.removeAllViews();
                    if(guided){
                        Button test=activity.button("Send test message",()->{});
                        test.setOnClickListener(pressed->testAgent(test,kind,url,token));
                        testRow.addView(test);
                        if(isHermes){
                            testRow.setOrientation(LinearLayout.VERTICAL);
                            Button manual=activity.settingRow("Enter signing secret manually",()->{
                                token.setVisibility(View.VISIBLE);
                                keyLabel.setVisibility(View.VISIBLE);
                                token.requestFocus();
                            });
                            testRow.addView(manual);
                        }
                    }
                    addressLabel.setText(isMuse?"Bridge address":kind.equals("Grok Bot")?"POST to":"Webhook endpoint");
                    keyLabel.setText(kind.equals("Hermes")?"Signing secret":isMuse?"Bridge key":kind.equals("Grok Bot")?"Routine key":"API key (if required)");
                }
                public void onNothingSelected(AdapterView<?> p){}
            });
            dialog("Send transcripts",form,"Save",()->{
                String kind=(String)agent.getSelectedItem();
                String target=kind.equals("None")?"":endpoint(url);
                String key=kind.equals("None")?"":token.getText().toString().trim();
                if ((kind.equals("Hermes")||kind.equals("Grok Bot")||kind.equals("Muse")) && key.isEmpty())
                    throw new IllegalArgumentException("Enter the key for this destination.");
                try { options.put("museGadget",kind.equals("Muse")).put("agent",kind).put("agentUrl",target).put("agentToken",key); book.saveOptions(options); }
                catch(Exception e){throw new IllegalStateException(e);}
            });
        } catch(Exception e){activity.toast("Could not read the transcript destination");}
    }
    void details(LinearLayout view,Recording recording){
        TextView preview=new TextView(activity);
        String note=store.recordingContext(recording.id);
        preview.setText(note);
        preview.setVisibility(note.isEmpty()?View.GONE:View.VISIBLE);
        view.addView(activity.settingRow("Edit name and context",()->recordingNote(recording,preview)));
        view.addView(preview);
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT transcript,error,stage FROM processing WHERE id=?",new String[]{recording.id})){
            if(c.moveToFirst()){
                label(view,store.processingStatus(recording.id));
                if("review".equals(c.getString(2))) action(view,"Send to agent",()->{
                    store.beginAgentDelivery(recording.id,"review");
                    ProcessingWorker.queueReviewed(activity,recording.id);
                });
                if ("done".equals(c.getString(2)) && !c.getString(0).isBlank()
                        && !"Transcript delivered".equals(store.processingStatus(recording.id))) {
                    String transcript = c.getString(0);
                    if (new MuseVault(activity).state().getCredentials()!=null)
                        view.addView(activity.button("Send transcript to Muse", () -> {
                            if (!store.claimManualSend(recording.id)) return;
                            activity.refreshScreen();
                            var app = activity.getApplicationContext();
                            new Thread(() -> {
                                boolean sent = false;
                                try {
                                    MuseTranscript.send(app,recording.createdIso,transcript,store.title(recording.id)+"\n"+store.recordingContext(recording.id),new ProviderBook(app,store).options().optString("agentInstructions"));
                                    sent=true;
                                } catch(Exception ignored) {}
                                try(Store result=new Store(app)){result.finishManualSend(recording.id,sent);}
                                ProcessingWorker.updates.postValue(recording.id);
                            }).start();
                        }));
                    try {
                        var route=book.options();
                        if (!"None".equals(route.optString("agent","None")))
                            view.addView(activity.button("Send transcript to "+route.optString("agent"),()->{
                                try { book.routeExisting(recording.id,route); ProcessingWorker.queueReviewed(activity,recording.id); }
                                catch(Exception e){activity.toast("Unable to queue transcript");}
                            }));
                    } catch(Exception e){activity.toast("Unable to read agent settings");}
                }
                if(!c.getString(0).isEmpty()){
                    String full=c.getString(0);
                    TextView summary=new TextView(activity);
                    summary.setTextIsSelectable(true);
                    summary.setVisibility(View.GONE);
                    view.addView(activity.button("Summarize on this phone",()->{
                        summary.setText(LocalSummary.extract(full));
                        summary.setVisibility(View.VISIBLE);
                    }));
                    view.addView(summary);
                    TextView transcript=new TextView(activity);
                    transcript.setText(full);transcript.setTextIsSelectable(true);transcript.setVisibility(View.GONE);
                    view.addView(activity.button("Full transcript",()->transcript.setVisibility(transcript.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE)));
                    view.addView(transcript);
                }
                if(!c.isNull(1))action(view,"Retry processing",()->{
                    store.getWritableDatabase().execSQL("UPDATE processing SET error=NULL WHERE id=?",new Object[]{recording.id});store.scheduleProcessing();
                });
            } else if(recording.localPath!=null){
                try {
                    var choices = book.choices();
                    if(choices.size()==1) view.addView(activity.button("Transcribe recording",()->{
                        try { book.enroll(recording.id,choices.get(0));activity.toast("Transcription queued");activity.refreshScreen(); }
                        catch(Exception e){activity.toast("Unable to queue transcription");}
                    }));
                    else if (!choices.isEmpty()) view.addView(activity.button("Transcribe with…", () ->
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
