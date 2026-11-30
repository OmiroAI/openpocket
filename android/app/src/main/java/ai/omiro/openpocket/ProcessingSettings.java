package ai.omiro.openpocket;

import android.app.*;
import android.database.Cursor;
import android.text.InputType;
import android.view.View;
import android.widget.*;
import org.json.JSONObject;
import java.util.*;

final class ProcessingSettings {
    private final Activity activity;
    private final Store store;
    private final SecureStore secrets;
    ProcessingSettings(Activity activity,Store store){
        this.activity=activity; this.store=store; secrets=new SecureStore(activity);
    }
    private void label(LinearLayout form,String value){
        TextView label=new TextView(activity);label.setText(value);form.addView(label);
    }
    private Spinner select(LinearLayout form,String name,String[] options,String selected){
        label(form,name); Spinner spinner=new Spinner(activity);
        ArrayAdapter<String> choices=new ArrayAdapter<>(activity,android.R.layout.simple_spinner_dropdown_item,options);
        spinner.setAdapter(choices);spinner.setSelection(Math.max(0,choices.getPosition(selected)));form.addView(spinner);return spinner;
    }
    private EditText field(LinearLayout form,String name,String value,boolean secret){
        EditText input=new EditText(activity);input.setSingleLine();input.setHint(name);
        if(secret)input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        input.setText(value);form.addView(input);return input;
    }
    void show(){
        JSONObject old=new JSONObject();
        WhisperModels catalog;
        try{
            catalog=WhisperModels.load(activity);
            String profile=store.processingProfile();
            if(profile!=null)old=new JSONObject(secrets.get("processing:"+profile));
        }catch(Exception e){Toast.makeText(activity,"Cannot read saved profile",Toast.LENGTH_LONG).show();return;}
        LinearLayout form=new LinearLayout(activity);form.setOrientation(LinearLayout.VERTICAL);form.setPadding(32,16,32,16);
        Spinner provider=select(form,"Transcription",new String[]{"On device","Remote Whisper","Disable processing for new recordings"},old.optBoolean("local",true)?"On device":"Remote Whisper");
        label(form, "On-device model · " + catalog.runtime);
        Spinner localModel = new Spinner(activity);
        var models = new ArrayAdapter<>(activity, android.R.layout.simple_spinner_dropdown_item, catalog.variants);
        localModel.setAdapter(models);
        localModel.setSelection(catalog.selection(old.optString("model")));
        form.addView(localModel);
        Button download=new Button(activity);download.setText("Download model for offline use");
        download.setOnClickListener(v->{
            String modelName=((WhisperModels.Variant)localModel.getSelectedItem()).id;
            ModelDownloadWorker.enqueue(activity,modelName);
            Toast.makeText(activity,"Model download queued: "+modelName,Toast.LENGTH_SHORT).show();
        });
        form.addView(download);
        EditText remote=field(form,"Whisper transcription URL",old.optString("whisperUrl"),false);
        EditText model=field(form,"Remote model name",old.optString("remoteModel","whisper-1"),false);
        EditText whisperToken=field(form,"Whisper bearer token (optional)",old.optString("whisperToken"),true);
        Spinner agent=select(form,"Send finished transcripts to",new String[]{"None","Hermes","Grok Bot","Muse","Generic webhook"},old.optString("agent"));
        EditText url=field(form,"Agent webhook HTTPS URL",old.optString("agentUrl"),false);
        EditText token=field(form,"Hermes signing secret or webhook bearer token",old.optString("agentToken"),true);
        Runnable fields=()->{
            boolean local=provider.getSelectedItemPosition()==0;
            boolean remoteProvider=provider.getSelectedItemPosition()==1;
            localModel.setEnabled(local);download.setVisibility(local?View.VISIBLE:View.GONE);
            remote.setVisibility(remoteProvider?View.VISIBLE:View.GONE);
            model.setVisibility(remoteProvider?View.VISIBLE:View.GONE);
            whisperToken.setVisibility(remoteProvider?View.VISIBLE:View.GONE);
            boolean routing=agent.getSelectedItemPosition()!=0 && (local||remoteProvider);
            agent.setEnabled(local||remoteProvider);
            url.setVisibility(routing?View.VISIBLE:View.GONE);
            token.setVisibility(routing?View.VISIBLE:View.GONE);
        };
        AdapterView.OnItemSelectedListener refresh=new AdapterView.OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){fields.run();}
            public void onNothingSelected(AdapterView<?> parent){fields.run();}
        };
        provider.setOnItemSelectedListener(refresh);agent.setOnItemSelectedListener(refresh);fields.run();
        label(form,"Applies to new recordings. On-device models download on first use (60–574 MB). Agent endpoints receive transcripts.");
        ScrollView scroll=new ScrollView(activity);scroll.addView(form);
        AlertDialog dialog=new AlertDialog.Builder(activity).setTitle("Processing providers").setView(scroll)
            .setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();dialog.show();
        dialog.getButton(-1).setOnClickListener(v->{
            try{
                if(provider.getSelectedItemPosition()==2){
                    store.getWritableDatabase().delete("processing_config",null,null);
                    dialog.dismiss();
                    Toast.makeText(activity,"Future recordings use the existing audio delivery settings",Toast.LENGTH_LONG).show();
                    return;
                }
                boolean local=provider.getSelectedItemPosition()==0, route=agent.getSelectedItemPosition()!=0;
                String remoteUrl=remote.getText().toString().trim(),agentUrl=url.getText().toString().trim();
                if(!local)AgentApi.validUrl(remoteUrl);
                if(route)AgentApi.validUrl(agentUrl);
                if((agent.getSelectedItem().equals("Hermes")||agent.getSelectedItem().equals("Grok Bot")) && token.length()==0)throw new IllegalArgumentException();
                String remoteModel=model.getText().toString().trim();
                if(!local&&!remoteModel.matches("[A-Za-z0-9_./:-]{1,160}"))throw new IllegalArgumentException();
                JSONObject profile=new JSONObject().put("local",local).put("model",local?((WhisperModels.Variant)localModel.getSelectedItem()).id:remoteModel)
                    .put("remoteModel",remoteModel).put("whisperUrl",remoteUrl).put("whisperToken",whisperToken.getText().toString())
                    .put("agent",agent.getSelectedItem()).put("agentUrl",agentUrl).put("agentToken",token.getText().toString());
                String id=UUID.randomUUID().toString();secrets.put("processing:"+id,profile.toString());
                store.getWritableDatabase().execSQL("INSERT OR REPLACE INTO processing_config VALUES(1,?)",new Object[]{id});
                dialog.dismiss(); Toast.makeText(activity,"Processing preferences saved",Toast.LENGTH_SHORT).show();
            } catch(Exception e){Toast.makeText(activity,"Check provider URLs and model name",Toast.LENGTH_LONG).show();}
        });
    }
    void details(LinearLayout view,Recording recording){
        try(Cursor c=store.getReadableDatabase().rawQuery("SELECT transcript,error FROM processing WHERE id=?",new String[]{recording.id})){
            if(c.moveToFirst()){
                label(view,store.processingStatus(recording.id));
                if(!c.getString(0).isEmpty()){
                    TextView transcript=new TextView(activity);transcript.setText(c.getString(0));transcript.setTextIsSelectable(true);view.addView(transcript);
                }
                if(!c.isNull(1))action(view,"Retry processing",()->{
                    store.getWritableDatabase().execSQL("UPDATE processing SET error=NULL WHERE id=?",new Object[]{recording.id});store.scheduleProcessing();
                });
            } else if(recording.localPath!=null && store.processingProfile()!=null && (recording.destinationId==null||recording.state.equals("delivered"))){
                action(view,"Process with current providers",()->{
                    store.getWritableDatabase().execSQL("INSERT OR IGNORE INTO processing(id,profile) SELECT ?,profile FROM processing_config",new Object[]{recording.id});store.scheduleProcessing();
                });
            }
        }
    }
    private void action(LinearLayout view,String name,Runnable run){
        Button button=new Button(activity);button.setText(name);button.setOnClickListener(v->{run.run();button.setEnabled(false);button.setText("Queued");});view.addView(button);
    }
}
