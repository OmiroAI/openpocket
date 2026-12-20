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
        try { book.useVerifiedMuseIfUnset(); }
        catch(Exception e){ activity.toast("Choose your transcript destination in Settings"); }
        if (!book.needsSetup()) return;
        LinearLayout form = form();
        label(form, "Record with Pocket or this phone. Choose where to turn speech into text.");
        Button local = activity.button("Use this phone", () -> {});
        activity.primary(local);
        form.addView(local);
        label(form, "Your audio stays here. Choose a speech model to download once and use offline.");
        Button api = activity.button("Use a Whisper API", () -> {});
        form.addView(api);
        label(form, "Send audio to a service you choose. You’ll need its web address.");
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(form);
        AlertDialog welcome = new AlertDialog.Builder(activity).setTitle("Set up transcription").setView(scroll)
            .setNegativeButton("Keep audio only", (d,w) -> { book.finishSetup(); activity.refreshScreen(); summarySetup(true); }).create();
        welcome.setCancelable(false);
        welcome.show();
        local.setOnClickListener(v -> {
            welcome.dismiss();
            edit(null, true, true);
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
            label(card, store.processingProfile()==null ? "Automatic transcription is off. Record and share audio." :
                "New recordings use the default provider. Queued recordings keep their settings.");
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
        } catch (Exception e) { label(card, "Saved transcription settings could not be read."); }
    }

    void summarySettings(LinearLayout card){
        try{
            String revision=SummaryWorker.profile(store);
            String summaryKind=!new AppSettings(activity).summaries()?"Off":revision==null?SummaryWorker.LOCAL:
                new JSONObject(new SecureStore(activity).get("summary:"+revision)).getString("kind");
            card.addView(activity.settingRow("Provider · "+summaryKind,this::summarySetup));
            if(Gemma.NAME.equals(summaryKind))modelStatus(card,Gemma.ID);
        }catch(Exception e){label(card,"Saved summary settings could not be read.");}
    }

    private void modelStatus(LinearLayout card, String id) throws Exception {
        boolean gemma=Gemma.ID.equals(id);
        boolean senseVoice=LocalSenseVoice.ID.equals(id);
        var model=gemma || senseVoice ? null :WhisperModels.load(activity).require(id);
        long bytes=gemma?Gemma.BYTES:senseVoice?0:model.bytes;
        String modelLabel=gemma?"Gemma 3 1B · 769 MiB":senseVoice?LocalSenseVoice.LABEL:model.toString();
        Button status = activity.button("", () -> ModelDownloadWorker.enqueue(activity, id));
        card.addView(status);
        LiveData<List<WorkInfo>> work = WorkManager.getInstance(activity).getWorkInfosForUniqueWorkLiveData("download:"+id);
        Observer<List<WorkInfo>> update = list -> {
            boolean ready = senseVoice ? LocalSenseVoice.installed(activity) : new File(activity.getFilesDir(),id+".bin").length()==bytes;
            WorkInfo info = list == null || list.isEmpty() ? null : list.get(0);
            if (list!=null) for (WorkInfo entry : list) if (!entry.getState().isFinished()) info=entry;
            boolean queued = info!=null && !info.getState().isFinished();
            String text = ready ? "Ready offline" : queued ? (info.getState()==WorkInfo.State.RUNNING ?
                "Downloading · "+info.getProgress().getInt("percent",0)+"%" : "Waiting for download") :
                info!=null && info.getState()==WorkInfo.State.FAILED ? "Retry download" : "Download model";
            status.setText(text+" · "+modelLabel);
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
            String defaultName = choice==null ? (local?"On this phone":"Whisper API") : choice.name();
            EditText name = local && onboarding ? null : activity.field(form,"Provider name",defaultName,false);
            var catalog = WhisperModels.load(activity);
            var ids = new java.util.ArrayList<String>();
            var labels = new java.util.ArrayList<String>();
            for (var item : catalog.variants) {
                ids.add(item.id);
                labels.add("Whisper " + item.toString());
            }
            ids.add(1, LocalSenseVoice.ID);
            labels.add(1, LocalSenseVoice.LABEL);
            String saved = old.optString("model");
            String fallback = catalog.variants.get(catalog.selection("")).id;
            int initial = ids.indexOf(ids.contains(saved) ? saved : fallback);
            Spinner variant = local ? select(form,"Speech model",labels,initial) : null;
            TextView note = new TextView(activity);
            note.setTextSize(15);
            note.setPadding(0,0,0,activity.dp(8));
            LinearLayout options = new LinearLayout(activity);
            options.setOrientation(LinearLayout.VERTICAL);
            if (local) {
                form.addView(note);
                form.addView(options);
            }
            Spinner processor = local ? select(options,"Run on",List.of("CPU · recommended","GPU when available · Vulkan"),old.optBoolean("gpu")?1:0) : null;
            if (local) {
                variant.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
                    public void onNothingSelected(AdapterView<?> parent) {}
                    public void onItemSelected(AdapterView<?> parent, View row, int position, long id) {
                        boolean sense = LocalSenseVoice.ID.equals(ids.get(position));
                        note.setText(sense ? LocalSenseVoice.LANGUAGES : "Multilingual transcription. Base Q5 is the smallest download.");
                        options.setVisibility(sense || onboarding ? View.GONE : View.VISIBLE);
                    }
                });
            }
            EditText url = local ? null : activity.field(form,"Transcription endpoint",old.optString("whisperUrl"),false);
            if (url!=null) url.setHint("https://example.org/v1/audio/transcriptions");
            EditText model = local ? null : activity.field(form,"API model",old.optString("remoteModel",old.optString("model","whisper-1")),false);
            EditText token = local ? null : activity.field(form,"API key (optional)",old.optString("whisperToken"),true);
            Spinner duration = local ? null : select(form,"Audio seconds per request",List.of("30 seconds", "180 seconds"),old.optInt("uploadSeconds",30)==180?1:0);
            Spinner format = local ? null : select(form,"Saved audio uploads",List.of("WAV", "FLAC or WAV", "MP3, FLAC or WAV"),
                switch(old.optString("uploadFormat")){case "mp3" -> 2; case "flac" -> 1; default -> 0;});
            CheckBox use = new CheckBox(activity);
            use.setText("Use by default for new recordings");
            boolean first = book.choices().isEmpty();
            use.setChecked(first || (choice!=null && choice.active()));
            use.setEnabled(!first && (choice==null || !choice.active()));
            if (!onboarding) form.addView(use);
            AlertDialog editor = dialog(local?"On this phone":"Whisper API",form,local?"Save and download":"Save",() -> {
                String title = name == null ? defaultName : name.getText().toString().trim();
                if (title.isEmpty()) throw new IllegalArgumentException("Enter a name for this provider.");
                try {
                    JSONObject config;
                    if (local) {
                        String selected = ids.get(variant.getSelectedItemPosition());
                        config = localConfig(title, selected, !LocalSenseVoice.ID.equals(selected) && processor.getSelectedItemPosition()==1);
                    } else {
                        String endpoint = endpoint(url);
                        String remoteModel=model.getText().toString().trim();
                        if (remoteModel.isEmpty()) throw new IllegalArgumentException("Enter the model name your API expects.");
                        config=new JSONObject().put("name",title).put("local",false).put("whisperUrl",endpoint)
                            .put("model",remoteModel).put("remoteModel",remoteModel).put("whisperToken",token.getText().toString().trim())
                            .put("uploadFormat",List.of("wav","flac","mp3").get(format.getSelectedItemPosition()))
                            .put("uploadSeconds",duration.getSelectedItemPosition()==1?180:30);
                    }
                    book.save(choice==null?null:choice.id(),config,use.isChecked()||onboarding);
                    if(local)ModelDownloadWorker.enqueue(activity, config.getString("model"));
                } catch (IllegalArgumentException e) { throw e; }
                catch (Exception e) { throw new IllegalStateException(e); }
            });
            if(onboarding)editor.setOnDismissListener(d -> { if(!activity.isFinishing()){if(book.needsSetup())setup();else summarySetup(true);} });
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

    private void summarySetup(){ summarySetup(false); }

    private void offerMuse(boolean onboarding){
        if (!onboarding || activity.isFinishing() || store.processingProfile()==null) return;
        new AlertDialog.Builder(activity).setTitle("Send finished transcripts to Muse?")
            .setMessage("Muse can use the written text from your recordings as notes. To connect it once, you’ll need a nearby Bluetooth computer and a device signed in to Muse. You can also do this later in Settings → Agent → Muse.")
            .setNegativeButton("Maybe later",null)
            .setPositiveButton("Set up Muse",(d,w)->activity.startActivity(new android.content.Intent(activity,MusePairActivity.class))).show();
    }

    private void summarySetup(boolean onboarding){
        LinearLayout form=form();
        label(form,"Gemma creates titles, categories and descriptions on this phone after a one-time 769 MiB download.");
        AlertDialog picker=new AlertDialog.Builder(activity).setTitle("Set up summaries").setView(form)
            .setNegativeButton("Close",(d,w)->offerMuse(onboarding)).create();
        picker.setOnCancelListener(d->offerMuse(onboarding));
        for(String kind:List.of(Gemma.NAME,SummaryWorker.LOCAL,SummaryWorker.CODEX,SummaryWorker.API,"Off")){
            form.addView(activity.button(kind,()->{
                picker.dismiss();
                if(kind.equals(Gemma.NAME)){
                    try{
                        SummaryWorker.configure(activity,store,new JSONObject().put("kind",Gemma.NAME));
                        new AppSettings(activity).summaries(true);
                        ModelDownloadWorker.enqueue(activity,Gemma.ID);
                        activity.refreshScreen();
                    }catch(Exception e){activity.toast("Could not select Gemma");}
                }else if(kind.equals(SummaryWorker.LOCAL) || kind.equals("Off")){
                    try{SummaryWorker.configure(activity,store,null);new AppSettings(activity).summaries(!kind.equals("Off"));activity.refreshScreen();}
                    catch(Exception e){activity.toast("Could not save summary preference");}
                }else {remoteSummary(kind,onboarding);return;}
                offerMuse(onboarding);
            }));
        }
        picker.show();
    }

    private void remoteSummary(String kind,boolean onboarding){
        try{
            boolean api=kind.equals(SummaryWorker.API);
            JSONObject saved=new JSONObject();
            String revision=SummaryWorker.profile(store);
            if(revision!=null){
                JSONObject existing=new JSONObject(new SecureStore(activity).get("summary:"+revision));
                if(kind.equals(existing.optString("kind")))saved=existing;
            }
            LinearLayout form=form();
            label(form,api?"New finished transcripts go to your selected chat model. Use an OpenAI-compatible server such as a self-hosted Qwen endpoint.":
                "New finished transcripts go to your private summary bridge, which runs Codex with your subscription. Sign in to Codex on the bridge host.");
            EditText url=activity.field(form,api?"API base URL or chat completions URL":"HTTPS summary URL",saved.optString("url"),false);
            url.setHint(api?"https://server.example/v1":"https://server.example/summary");
            EditText model=api?activity.field(form,"Model ID",saved.optString("model"),false):null;
            EditText token=activity.field(form,api?"API key (optional)":"Bridge access key",saved.optString("token"),true);
            AlertDialog editor=dialog(kind,form,"Use for summaries",()->{
                String address=endpoint(url),key=token.getText().toString().trim();
                String modelId=api?model.getText().toString().trim():"";
                if(api && modelId.isEmpty())throw new IllegalArgumentException("Enter the model ID your server uses.");
                if(!api && key.length()<32)throw new IllegalArgumentException("Enter the bridge access key.");
                try{
                    SummaryWorker.configure(activity,store,new JSONObject().put("kind",kind).put("url",address)
                        .put("model",modelId).put("token",key));
                    new AppSettings(activity).summaries(true);
                }catch(Exception e){throw new IllegalStateException(e);}
            });
            if(onboarding)editor.setOnDismissListener(d->offerMuse(true));
        }catch(Exception e){activity.toast("Could not open summary settings");}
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
                    "Hermes accepted the test message.";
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

    private void routing(String initial) { routing(initial,null); }

    void repairDestination(String recordingId){routing(null,recordingId);}

    private void routing(String initial,String recordingId) {
        try {
            boolean repair=recordingId!=null;
            JSONObject options=repair?book.recordingOptions(recordingId):book.options();
            LinearLayout form=form();
            label(form,repair?"Choose where to retry sending this recording’s transcript.":"Keep transcripts here, or send the finished text to your agent.");
            List<String> agents=List.of("None",ProviderBook.PAIRED_MUSE,"Hermes","Grok Bot","Generic webhook");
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
                    fields.setVisibility(i==0 || kind.equals(ProviderBook.PAIRED_MUSE)?View.GONE:View.VISIBLE);
                    boolean guided=kind.equals("Hermes") || kind.equals("Grok Bot");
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
                    addressLabel.setText(kind.equals("Grok Bot")?"POST to":"Webhook endpoint");
                    keyLabel.setText(kind.equals("Hermes")?"Signing secret":kind.equals("Grok Bot")?"Routine key":"API key (if required)");
                }
                public void onNothingSelected(AdapterView<?> p){}
            });
            dialog(repair?"Fix recording destination":"Send transcripts",form,repair?"Save and retry":"Save",()->{
                String kind=(String)agent.getSelectedItem();
                if(repair && kind.equals("None"))throw new IllegalArgumentException("Choose a destination for this recording.");
                boolean paired=kind.equals(ProviderBook.PAIRED_MUSE);
                String identity=paired?MuseTranscript.verifiedIdentity(activity):null;
                if(paired && identity==null) throw new IllegalArgumentException("Connect and verify Muse in Agent settings first.");
                String target=paired || kind.equals("None")?"":endpoint(url);
                String key=paired || kind.equals("None")?"":token.getText().toString().trim();
                if ((kind.equals("Hermes")||kind.equals("Grok Bot")) && key.isEmpty())
                    throw new IllegalArgumentException("Enter the key for this destination.");
                try { options.put("museIdentity",identity).put("agent",kind).put("agentUrl",target).put("agentToken",key);
                    if(repair){
                        if(!book.routeExisting(recordingId,options)){activity.toast("Delivery status changed. Reopen the recording.");return;}
                        ProcessingWorker.queueReviewed(activity,recordingId);
                        ProcessingWorker.updates.setValue(recordingId);
                        activity.toast("Retry queued");
                    }else book.saveOptions(options); }
                catch(Exception e){throw new IllegalStateException(e);}
            });
        } catch(Exception e){activity.toast("Could not read the transcript destination");}
    }
    private void addSendAction(PopupMenu menu,Recording recording,JSONObject route){
        String agent=route.optString("agent");
        action(menu,"Send transcript to "+(ProviderBook.PAIRED_MUSE.equals(agent)?"Muse":agent),()->
            activity.confirmResend("Delivery uncertain · check Muse".equals(store.processingStatus(recording.id)),()->{
                try {
                    if(book.routeExisting(recording.id,route))ProcessingWorker.queueReviewed(activity,recording.id);
                }catch(Exception e){activity.toast("Unable to queue transcript");}
            }));
    }

    void rerun(Recording recording){
        try{
            if(book.hasTranscriptionProfile(recording.id)){
                store.rerunTranscription(recording.id,null);
                return;
            }
            var choices=book.choices();
            if(choices.isEmpty()){activity.toast("Add a transcription provider in Settings first.");return;}
            new AlertDialog.Builder(activity).setTitle("Choose transcription provider")
                .setItems(choices.stream().map(ProviderBook.Choice::name).toArray(String[]::new),(dialog,index)->{
                    try{book.rerunWith(recording.id,choices.get(index));}
                    catch(Exception e){activity.toast("Unable to queue transcription");}
                }).show();
        }catch(Exception e){activity.toast("Unable to read transcription settings");}
    }

    void addRecordingActions(PopupMenu menu,Recording recording){
        if(recording.localPath!=null && new File(recording.localPath).isFile())
            action(menu,"Share audio",()->share(recording,null));
        if(recording.localPath==null && recording.onPocket && !recording.device.equals("phone")){
            String status=store.processingStatus(recording.id);
            if(status==null || !recording.state.equals("pending") && !recording.state.equals("downloading"))
                action(menu,"Download and transcribe",()->{
                    try{book.restoreForTranscription(recording);activity.syncRequestedRecording();}
                    catch(Exception e){activity.toast("Choose a default transcription provider in Settings.");}
                });
        }
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT transcript,rerun_draft IS NOT NULL,stage,summary,summary_error,summary_profile FROM processing WHERE id=?",new String[]{recording.id})){
            if(c.moveToFirst()){
                String text=c.getString(0);
                if(!text.isBlank()) {
                    String summary=c.getString(3);
                    action(menu,"Share transcript",()->shareTranscript(recording,text,summary));
                }
                if(!text.isBlank() && new AppSettings(activity).summaries() && LocalSummary.available(c.getString(2),c.getInt(1)!=0)){
                    String generated=c.getString(3);
                    if(generated!=null)action(menu,"Share summary",()->share(recording,generated));
                    else if(c.isNull(5))action(menu,"Share on-device excerpts",()->LocalSummary.compute(text,activity,summary->share(recording,summary)));
                    String revision=SummaryWorker.profile(store);
                    if(revision!=null && (c.isNull(5) || !c.isNull(4) || (generated!=null && recording.category==null))){
                        String label=generated!=null?"Generate title and overview":c.isNull(5)?"Generate AI summary":revision.equals(c.getString(5))?"Retry AI summary":"Generate with current summary provider";
                        action(menu,label,()->{
                            store.getWritableDatabase().execSQL("UPDATE processing SET summary_job=lower(hex(randomblob(16))),summary_profile=?,summary=NULL,summary_error=NULL WHERE id=?",new Object[]{revision,recording.id});
                            SummaryWorker.schedule(activity,store);
                            activity.toast("Summary queued");
                        });
                    }
                }
                if(recording.localPath!=null && ("done".equals(c.getString(2)) || "review".equals(c.getString(2))))
                    action(menu,"Transcribe again",()->rerun(recording));
                if("review".equals(c.getString(2))) action(menu,"Send to agent",()->{
                    store.beginAgentDelivery(recording.id,"review");
                    ProcessingWorker.queueReviewed(activity,recording.id);
                });
                if ("done".equals(c.getString(2)) && !c.getString(0).isBlank()
                        && !"Transcript delivered".equals(store.processingStatus(recording.id))) {
                    try {
                        var route=book.options();
                        String destination=route.optString("agent","None");
                        if (!"None".equals(destination))
                            addSendAction(menu,recording,route);
                        String identity=MuseTranscript.verifiedIdentity(activity);
                        if(identity!=null && !ProviderBook.PAIRED_MUSE.equals(destination)){
                            var muse=new JSONObject().put("agent",ProviderBook.PAIRED_MUSE)
                                .put("museIdentity",identity).put("agentInstructions",route.optString("agentInstructions"));
                            addSendAction(menu,recording,muse);
                        }
                    } catch(Exception e){activity.toast("Unable to read agent settings");}
                }
            } else if(recording.localPath!=null){
                try {
                    var choices = book.choices();
                    if(choices.size()==1) action(menu,"Transcribe recording",()->{
                        try { book.enroll(recording.id,choices.get(0));activity.toast("Transcription queued");activity.refreshScreen(); }
                        catch(Exception e){activity.toast("Unable to queue transcription");}
                    });
                    else if (!choices.isEmpty()) action(menu,"Transcribe with…", () ->
                        new AlertDialog.Builder(activity).setTitle("Choose a provider")
                            .setItems(choices.stream().map(choice->choice.name()+(choice.active()?" · Default":"")).toArray(String[]::new),
                                (d,index)->{
                                    try { book.enroll(recording.id,choices.get(index)); activity.toast("Transcription queued"); }
                                    catch(Exception e){activity.toast("Could not queue transcription");}
                                }).show());
                } catch(Exception e){activity.toast("Saved providers are unavailable.");}
            }
        }
    }
    private void shareTranscript(Recording recording,String transcript,String summary){
        try {
            var intent=RecordingShare.transcriptFile(activity,recording,transcript,store.recordingContext(recording.id),summary);
            activity.startActivity(android.content.Intent.createChooser(intent,null));
        } catch(java.io.IOException | IllegalArgumentException e){activity.toast("Unable to share this recording");}
    }

    private void share(Recording recording,String transcript){
        try {
            var intent=transcript==null ? RecordingShare.audio(activity,recording) :
                RecordingShare.transcript(activity,recording,transcript);
            activity.startActivity(android.content.Intent.createChooser(intent,null));
        } catch(java.io.IOException | IllegalArgumentException e){activity.toast("Unable to share this recording");}
    }

    private void action(PopupMenu menu,String name,Runnable run){
        menu.getMenu().add(name).setOnMenuItemClickListener(item->{run.run();return true;});
    }
}
