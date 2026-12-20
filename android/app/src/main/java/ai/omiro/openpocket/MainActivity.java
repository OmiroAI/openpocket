package ai.omiro.openpocket;

import android.Manifest;
import android.app.*;
import android.os.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.bluetooth.*;
import android.bluetooth.le.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.text.DateFormat;
import java.util.*;

public class MainActivity extends Activity {
    private int ink, muted, paper, accent, soft, surface;
    private Store store;private AppSettings settings;private SecureStore secrets;private SyncEngine engine;
    private LinearLayout root,content;private ScrollView scroll;private SyncEngine.Transport displayedTransport;private String status="Ready to connect";private boolean settingsScreen;private boolean attentionOnly;
    private final androidx.lifecycle.Observer<String> processingUpdates=id->{if(!settingsScreen)renderRecordings();};
    private boolean libraryScreen, deliveredOnly, phoneSource, controlPending;
    private MicWaveform waveform;
    private MediaRecorder waveformSource;
    private final androidx.lifecycle.Observer<PhoneCaptureService> captureUpdates=capture->{
        MediaRecorder mic=capture==null?null:capture.mic;
        if(mic!=waveformSource){waveformSource=mic;waveform=mic==null?null:new MicWaveform(this,mic,accent);}
        if(capture!=null && capture.live!=null)waveform=new MicWaveform(this,()->capture.live==null?0:capture.live.amplitude,accent);
        if(capture!=null)offerSessionNotifications();
        if(!settingsScreen)renderRecordings();
    };
    private void offerSessionNotifications(){
        if(!hasWindowFocus() || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED ||
            getPreferences(MODE_PRIVATE).getBoolean("asked_session_notifications",false))return;
        getPreferences(MODE_PRIVATE).edit().putBoolean("asked_session_notifications",true).apply();
        requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS},13);
    }
    private void startPhone(){
        if(checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},11);return;
        }
        try {
            String profile=store.processingProfile();
            if(profile==null){beginPhone(null);return;}
            org.json.JSONObject config=new org.json.JSONObject(secrets.get("processing:"+profile));
            String disclosure=config.optBoolean("local") ? "Completed audio chunks will be transcribed on this phone while recording." :
                "Completed audio chunks will be sent to your selected remote transcription service while recording. This starts before you tap Stop.";
            new AlertDialog.Builder(this).setTitle("Transcribe while recording?")
                .setMessage(disclosure+" Transcription failures do not stop capture. You can also transcribe after saving.")
                .setPositiveButton("Transcribe during capture",(d,w)->beginPhone(profile))
                .setNegativeButton("Transcribe after saving",(d,w)->beginPhone(null)).setNeutralButton("Cancel",null).show();
        }catch(Exception e){toast("Could not read transcription provider");}
    }
    private void beginPhone(String profile){
        Intent start=new Intent(this,PhoneCaptureService.class).setAction("start");
        if(profile!=null)start.putExtra("liveProfile",profile);
        startForegroundService(start);
    }
    private void commandPhone(String action){startService(new Intent(this,PhoneCaptureService.class).setAction(action));}
    private void stopPhone(){commandPhone("save");}
    private void confirmDiscardPhone(){
        PhoneCaptureService capture=PhoneCaptureService.session.getValue();
        if(capture==null)return;
        confirmRemoval("Discard this recording?","The audio will be deleted from this phone.",
            capture.paused?"Keep paused":"Keep recording","Discard",()->{
                if(PhoneCaptureService.session.getValue()==capture)commandPhone("discard");
            });
    }

    private final Handler handler=new Handler();private MediaPlayer player;private ScanCallback scanning;
    private Runnable afterPermission;private ProgressBar transferProgress;private TextView transferLabel;private TextView recorderFeedback,storageUsage;private Runnable scanTimeout;
    private EditText deviceInput,bindingInput;
    @Override public void onCreate(Bundle state){super.onCreate(state);
        ink=getColor(R.color.pocket_ink); muted=getColor(R.color.pocket_muted); paper=getColor(R.color.pocket_page);
        accent=getColor(R.color.pocket_accent); soft=getColor(R.color.pocket_soft); surface=getColor(R.color.pocket_surface);
        engine=SyncEngine.shared(this);store=engine.store;settings=new AppSettings(this);secrets=new SecureStore(this);phoneSource=getPreferences(MODE_PRIVATE).getBoolean("phone_source",settings.device().isBlank());getWindow().setStatusBarColor(paper);getWindow().setNavigationBarColor(paper);getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);render();new ProcessingSettings(this,store).setup();}
    private final SyncEngine.Listener syncUpdates=s->runOnUiThread(()->{
        status=s;
        if(engine.transferring())offerSessionNotifications();
        if(settingsScreen){updateStorage();return;}
        SyncEngine.DownloadProgress current=engine.activeDownload();
        if(s.contains("%") && current!=null && transferLabel!=null &&
                current.id().equals(transferLabel.getTag()) && displayedTransport==current.transport()){
            updateTransferLabel();
            updateDownloadLabel();
        }else renderRecordings();
    });
    @Override protected void onStart(){super.onStart();engine.listener(syncUpdates);PhoneCaptureService.session.observeForever(captureUpdates);ProcessingWorker.updates.observeForever(processingUpdates);store.scheduleProcessing();if(locationEnabled())store.location.start();if(!BuildConfig.DEBUG||!getIntent().getBooleanExtra("bench",false))engine.visible(true);}
    @Override protected void onStop(){super.onStop();engine.listener(null);ProcessingWorker.updates.removeObserver(processingUpdates);store.location.stop();PhoneCaptureService.session.removeObserver(captureUpdates);stopScan();stopPlayback();engine.visible(false);}

    private boolean hasPermissions(){return checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)==PackageManager.PERMISSION_GRANTED&&checkSelfPermission(Manifest.permission.BLUETOOTH_SCAN)==PackageManager.PERMISSION_GRANTED;}
    private boolean permission(){if(hasPermissions()&&(!settings.preferWifi()||checkSelfPermission(Manifest.permission.NEARBY_WIFI_DEVICES)==PackageManager.PERMISSION_GRANTED))return true;requestPermissions(new String[]{Manifest.permission.BLUETOOTH_SCAN,Manifest.permission.BLUETOOTH_CONNECT,Manifest.permission.NEARBY_WIFI_DEVICES},10);return false;}
    private void withPermission(Runnable action){if(permission())action.run();else afterPermission=action;}
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results){super.onRequestPermissionsResult(code,p,results);if(code==13)return;if(code==12){setLocation(results.length>0 && results[0]==PackageManager.PERMISSION_GRANTED);renderSettings();return;}if(code==11){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)startPhone();else toast("Microphone permission is needed to record on this phone");return;}Runnable next=afterPermission;afterPermission=null;if(hasPermissions()){if(next!=null)next.run();}else toast("Allow Nearby devices in Android Settings to connect to Pocket");}
    int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    private TextView text(String value,int size,int color){TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(color);v.setPadding(0,dp(5),0,dp(5));return v;}
    private void title(LinearLayout parent,String value,int size){TextView v=text(value,size,ink);v.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));parent.addView(v);}
    private GradientDrawable background(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private LinearLayout card(){LinearLayout l=column();l.setPadding(dp(18),dp(14),dp(18),dp(14));l.setBackground(background(surface,16));LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.setMargins(0,dp(8),0,dp(8));content.addView(l,lp);return l;}
    Button button(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setAllCaps(false);b.setTextSize(14);b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));b.setTextColor(accent);b.setStateListAnimator(null);b.setBackgroundTintList(null);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((accent & 0x00ffffff) | 0x18000000),background(soft,12),null));b.setMinimumHeight(dp(48));b.setPadding(dp(12),dp(10),dp(12),dp(10));LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-1,-2);bp.setMargins(dp(3),dp(6),dp(3),dp(6));b.setLayoutParams(bp);b.setOnClickListener(v->action.run());return b;}
    Button settingRow(String label,Runnable action) {
        Button row=button(label,action);
        android.util.TypedValue style=new android.util.TypedValue();
        getTheme().resolveAttribute(android.R.attr.selectableItemBackground,style,true);
        row.setBackgroundResource(style.resourceId);
        row.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
        row.setTextColor(ink);
        row.setCompoundDrawablesRelativeWithIntrinsicBounds(0,0,R.drawable.ic_chevron,0);
        return row;
    }
    void primary(Button b){b.setTextColor(Color.WHITE);b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x30ffffff),background(accent,12),null));}
    private void eyebrow(LinearLayout parent,String value){TextView t=text(value,13,muted);parent.addView(t);}
    private View navItem(String label,boolean selected,int tab){
        LinearLayout item=column();item.setGravity(Gravity.CENTER);item.setPadding(0,dp(8),0,dp(8));item.setMinimumHeight(dp(80));
        android.widget.ImageView icon=new android.widget.ImageView(this);icon.setImageResource(tab==2?R.drawable.ic_settings:tab==1?R.drawable.ic_library:R.drawable.ic_mic);icon.setColorFilter(selected?accent:muted);icon.setPadding(dp(20),dp(4),dp(20),dp(4));icon.setBackground(background(selected?soft:Color.TRANSPARENT,20));item.addView(icon,new LinearLayout.LayoutParams(dp(64),dp(32)));
        TextView name=text(label,12,selected?accent:muted);name.setGravity(Gravity.CENTER);name.setTypeface(null,selected?Typeface.BOLD:Typeface.NORMAL);item.addView(name);item.setContentDescription(label);item.setSelected(selected);item.setFocusable(true);item.setClickable(true);item.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((accent & 0x00ffffff) | 0x18000000),null,background(Color.WHITE,0)));item.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        item.setOnClickListener(v->{if(!selected){settingsScreen=tab==2;libraryScreen=tab==1;attentionOnly=false;deliveredOnly=false;render();}});return item;
    }
    void refreshScreen(){if(settingsScreen)renderSettings();else renderRecordings();}
    private void render(){root=column();root.setFocusableInTouchMode(true);root.requestFocus();root.setBackgroundColor(paper);setContentView(root);
        root.setOnApplyWindowInsetsListener((v,insets)->{android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.ime());v.setPadding(0,bars.top,0,bars.bottom);return insets;});root.requestApplyInsets();
        LinearLayout header=new LinearLayout(this);header.setGravity(Gravity.CENTER_VERTICAL);header.setPadding(dp(20),dp(12),dp(12),dp(8));
        android.widget.ImageView logo=new android.widget.ImageView(this);
        logo.setImageResource(R.drawable.pocket_logo);
        logo.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams logoParams=new LinearLayout.LayoutParams(dp(36),dp(44));
        logoParams.setMarginEnd(dp(10));
        header.addView(logo,logoParams);
        TextView heading=text(settingsScreen?"Settings":libraryScreen?"Library":"Record",32,ink);heading.setTypeface(Typeface.DEFAULT_BOLD);header.addView(heading,new LinearLayout.LayoutParams(0,-2,1));ImageButton more=new ImageButton(this);more.setImageResource(R.drawable.ic_more);more.setColorFilter(ink);more.setContentDescription("More options");more.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf((accent & 0x00ffffff) | 0x18000000),null,background(Color.WHITE,24)));more.setOnClickListener(v->bulkActions(v));header.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));root.addView(header);
        scroll=new ScrollView(this);scroll.setFillViewport(true);content=column();content.setPadding(dp(20),0,dp(20),dp(16));scroll.addView(content);root.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        View divider=new View(this);divider.setBackgroundColor(getColor(R.color.pocket_divider));root.addView(divider,new LinearLayout.LayoutParams(-1,dp(1)));
        LinearLayout nav=new LinearLayout(this);nav.setBackgroundColor(surface);nav.addView(navItem("Record",!settingsScreen&&!libraryScreen,0),new LinearLayout.LayoutParams(0,-2,1));nav.addView(navItem("Library",!settingsScreen&&libraryScreen,1),new LinearLayout.LayoutParams(0,-2,1));nav.addView(navItem("Settings",settingsScreen,2),new LinearLayout.LayoutParams(0,-2,1));root.addView(nav);
        if(settingsScreen)renderSettings();else renderRecordings();}
    private String recordingTime(Recording r){
        Date date=new Date(r.createdAt);
        String day=android.text.format.DateUtils.isToday(r.createdAt)?"Today":DateFormat.getDateInstance(DateFormat.MEDIUM).format(date);
        return day+", "+android.text.format.DateFormat.getTimeFormat(this).format(date);
    }
    private String downloadName(Recording r){
        return recordingTime(r)+" · "+RecordingPresentation.duration(r.durationSeconds);
    }
    private void switchWifi(String id){
        new AlertDialog.Builder(this).setTitle("Switch to Wi-Fi?")
            .setMessage("This recording will start downloading again from the beginning.")
            .setNegativeButton("Keep Bluetooth",null)
            .setPositiveButton("Restart on Wi-Fi",(d,w)->{
                String error=engine.switchToWifi(id);
                if(error!=null)toast(error);
            }).show();
    }
    private void downloadMenu(View anchor,SyncEngine.DownloadProgress progress){
        PopupMenu popup=new PopupMenu(this,anchor);
        if(progress.transport()==SyncEngine.Transport.BLUETOOTH)
            popup.getMenu().add("Switch to Wi-Fi").setOnMenuItemClickListener(item->{switchWifi(progress.id());return true;});
        boolean paused=settings.downloadsPaused();
        popup.getMenu().add(paused?"Resume downloads":"Pause after this recording").setOnMenuItemClickListener(item->{
            if(paused)withPermission(engine::resumeDownloads);else engine.pauseDownloads(false);
            return true;
        });
        popup.getMenu().add("Stop downloads now").setOnMenuItemClickListener(item->{engine.pauseDownloads(true);return true;});
        popup.show();
    }
    private void downloadCard(){
        SyncEngine.DownloadProgress progress=engine.transferring()?engine.activeDownload():null;
        if(progress==null && !settings.downloadsPaused())return;
        LinearLayout panel=card();
        panel.setPadding(dp(16),dp(4),dp(8),dp(14));
        LinearLayout row=new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        panel.addView(row);
        if(progress==null){
            addGlyph(row,R.drawable.ic_pause,accent,22);
            row.addView(text("Downloads paused",16,ink),new LinearLayout.LayoutParams(0,-2,1));
            row.addView(button("Resume",()->withPermission(engine::resumeDownloads)),new LinearLayout.LayoutParams(-2,-2));
            return;
        }
        displayedTransport=progress.transport();
        boolean wifi=displayedTransport!=SyncEngine.Transport.BLUETOOTH;
        ImageView icon=addGlyph(row,wifi?R.drawable.ic_wifi:R.drawable.ic_bluetooth,muted,20);
        icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        icon.setContentDescription(displayedTransport.label);
        String batch=settings.downloadsPaused()?"Pausing after this recording":engine.batchLabel();
        row.addView(text(batch,14,muted),new LinearLayout.LayoutParams(0,-2,1));
        transferLabel=text("",14,accent);
        transferLabel.setTag(progress.id());
        row.addView(transferLabel);
        ImageButton more=new ImageButton(this);
        more.setImageResource(R.drawable.ic_more);
        more.setColorFilter(ink);
        more.setBackgroundColor(Color.TRANSPARENT);
        more.setContentDescription("Download controls");
        more.setOnClickListener(v->downloadMenu(v,progress));
        row.addView(more,new LinearLayout.LayoutParams(dp(48),dp(48)));
        Recording current=store.recording(progress.id());
        if(current!=null){
            TextView name=tileText(downloadName(current),16,ink);
            name.setTypeface(Typeface.DEFAULT_BOLD);
            panel.addView(name);
        }
        transferProgress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        transferProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(accent));
        LinearLayout.LayoutParams bar=new LinearLayout.LayoutParams(-1,dp(6));
        bar.setMargins(0,dp(8),dp(8),0);
        panel.addView(transferProgress,bar);
        updateTransferLabel();
        if(engine.switchMessage()!=null && !wifi)panel.addView(text(engine.switchMessage(),14,muted));
    }
    private void renderRecordings(){if(content==null||settingsScreen)return;int y=scroll.getScrollY();content.removeAllViews();transferProgress=null;transferLabel=null;downloadTile=null;
        List<Recording> records;
        if(!libraryScreen){
            LinearLayout connection=card();
            connection.setBackground(background(soft,20));
            captureControls(connection);
            downloadCard();
            records=store.recentRecordings();
            LinearLayout header=new LinearLayout(this);
            header.setGravity(Gravity.CENTER_VERTICAL);
            TextView recent=text("Recent recordings",19,ink);
            recent.setTypeface(Typeface.DEFAULT_BOLD);
            header.addView(recent,new LinearLayout.LayoutParams(0,-2,1));
            if(!records.isEmpty()){
                Button all=button("See all",()->{libraryScreen=true;attentionOnly=false;deliveredOnly=false;render();});
                all.setBackgroundColor(Color.TRANSPARENT);
                header.addView(all,new LinearLayout.LayoutParams(-2,-2));
            }
            content.addView(header);
        } else {
            records=store.recordings();
            downloadCard();
            LinearLayout filters=new LinearLayout(this);
            filter(filters,"All",!attentionOnly && !deliveredOnly,0);
            filter(filters,"Needs attention",attentionOnly,1);
            filter(filters,"Delivered",deliveredOnly,2);
            content.addView(filters);
            records.removeIf(r -> {
                String processing=store.processingStatus(r.id);
                return (deliveredOnly && !r.delivered()) ||
                    (attentionOnly && !(r.localPath==null && r.state.equals("failed")) &&
                        (processing==null || !(processing.contains("needs attention") || processing.equals("Delivery uncertain · check Muse"))) && !"Summary needs attention".equals(store.summaryStatus(r.id,false)));
            });
        }
        if(records.isEmpty()){
            LinearLayout empty=card();
            title(empty,attentionOnly && libraryScreen?"All caught up":deliveredOnly && libraryScreen?"No deliveries yet":"No recordings yet",18);
            empty.addView(text(libraryScreen && (attentionOnly || deliveredOnly)?"Recordings with this status appear here.":
                "Record on this phone or connect your Pocket. Your recordings and transcripts appear here.",14,muted));
        }
        String previousDay="";
        for(Recording r:records){String day=DateFormat.getDateInstance(DateFormat.MEDIUM).format(new Date(r.createdAt));if(libraryScreen && !day.equals(previousDay)){eyebrow(content,day);previousDay=day;}
            addRecordingTile(r);
        }
        scroll.post(()->scroll.scrollTo(0,y));
    }

    private TextView tileText(String label,int size,int color){
        TextView view=text(label,size,color);
        view.setPadding(0,0,0,0);
        return view;
    }

    private void addRecordingTile(Recording r){
        boolean untitledPocket=r.title.isBlank() && !r.device.equals("phone");
        String name=untitledPocket?downloadName(r):r.title.isBlank()?"Phone recording":r.title;
        String captured=recordingTime(r);
        String processing=store.processingStatus(r.id);
        String state=recordingStatus(r,processing);
        String summary=store.summaryStatus(r.id,settings.summaries());
        FrameLayout tile=new FrameLayout(this);
        tile.setMinimumHeight(dp(62));
        tile.setPadding(dp(12),dp(2),dp(4),dp(2));
        tile.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x18701fa3),background(surface,10),null));
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(-1,-2);
        bounds.setMargins(0,dp(4),0,dp(4));
        content.addView(tile,bounds);
        LinearLayout identity=column();
        identity.setPadding(0,0,dp(8),0);
        tile.addView(identity,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
        TextView heading=tileText(name,16,ink);
        heading.setTypeface(Typeface.DEFAULT_BOLD);
        heading.setSingleLine(true);
        heading.setEllipsize(android.text.TextUtils.TruncateAt.END);
        heading.setPaddingRelative(0,0,dp(40),0);
        identity.addView(heading);
        long seconds=r.durationSeconds;
        String duration=RecordingPresentation.compactDuration(seconds);
        String time=android.text.format.DateFormat.getTimeFormat(this).format(new Date(r.createdAt));
        LinearLayout metadata=new LinearLayout(this);
        metadata.setGravity(Gravity.CENTER_VERTICAL);
        metadata.setPadding(0,dp(6),0,0);
        identity.addView(metadata);
        if(!untitledPocket){
            metadata.addView(tileText(libraryScreen?time:recordingTime(r),12,muted));
            tileDivider(metadata);
            metadata.addView(tileText(duration,12,muted));
            tileDivider(metadata);
        }
        if(r.onPocket)addGlyph(metadata,R.drawable.ic_pocket,muted,16);
        if(r.localPath!=null)addGlyph(metadata,R.drawable.ic_phone,muted,16);
        if(!r.onPocket && r.localPath==null)addGlyph(metadata,R.drawable.ic_audio_removed,muted,16);
        String description=name+". "+captured+". "+RecordingPresentation.duration(seconds)+". "+state+
            (summary==null?"":". "+summary)+". "+audioLocation(r);
        tile.setContentDescription(description);

        var statuses=TileStatus.forRecording(r,state,summary,ProcessingWorker.isSending(r.id));
        TileStatus active=null;
        if(!statuses.isEmpty())tileDivider(metadata);
        boolean hasIndicator=false;
        for(TileStatus status:statuses){
            if(status.phase()==TileStatus.Phase.ACTIVE){
                if(active==null)active=status;
                continue;
            }
            hasIndicator=true;
            int tint=status.phase()==TileStatus.Phase.DONE?getColor(R.color.pocket_delivered):muted;
            addGlyph(metadata,status.icon(),tint,16);
            if(status.phase()==TileStatus.Phase.QUEUED)addGlyph(metadata,R.drawable.ic_time,muted,16);
            if(status.phase()==TileStatus.Phase.FAILED)addGlyph(metadata,R.drawable.ic_issue,getColor(R.color.pocket_warning),16);
        }
        if(active!=null){
            if(hasIndicator)tileDivider(metadata);
            addGlyph(metadata,active.icon(),accent,16);
            ProgressBar ring=new ProgressBar(this,null,android.R.attr.progressBarStyleSmall);
            ring.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            ring.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(accent));
            metadata.addView(ring,new LinearLayout.LayoutParams(dp(12),dp(12)));
            int secondary=getColor(R.color.pocket_task_detail);
            boolean download=active.icon()==R.drawable.ic_download;
            TextView label=tileText(download?"":active.label(),12,download?ink:secondary);
            label.setPaddingRelative(dp(3),0,0,0);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            metadata.addView(label);
            if(download){
                ImageView transport=addGlyph(metadata,R.drawable.ic_bluetooth,secondary,16);
                downloadTile=new DownloadTile(r.id,tile,description,label,transport);
                updateDownloadLabel();
            }
        }
        tileAction(tile,R.drawable.ic_more,"More recording actions",v->recordingActions(v,r));
        tile.setFocusable(true);
        tile.setScreenReaderFocusable(true);
        tile.setOnClickListener(v->readTranscript(r));
    }

    private void tileDivider(LinearLayout row){
        TextView dot=tileText("·",12,muted);
        dot.setPadding(dp(4),0,dp(4),0);
        row.addView(dot);
    }

    private void tileAction(FrameLayout row,int icon,String label,View.OnClickListener action){
        ImageButton button=new ImageButton(this);
        button.setImageResource(icon);
        button.setColorFilter(ink);
        button.setPadding(dp(14),dp(3),dp(14),dp(25));
        button.setScaleType(ImageView.ScaleType.FIT_CENTER);
        button.setContentDescription(label);
        button.setTooltipText(label);
        button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x18701fa3),null,background(surface,24)));
        button.setOnClickListener(action);
        FrameLayout.LayoutParams target=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.END);
        row.addView(button,target);
    }

    private String audioLocation(Recording r){
        if(r.onPocket)return r.localPath==null?"On Pocket only":"On Pocket and phone";
        return r.localPath==null?"Audio removed completely":"On phone only";
    }

    private ImageView addGlyph(LinearLayout row,int icon,int color,int sizeDp){
        ImageView glyph=new ImageView(this);
        glyph.setImageResource(icon);
        glyph.setColorFilter(color);
        glyph.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams bounds=new LinearLayout.LayoutParams(dp(sizeDp),dp(sizeDp));
        bounds.setMarginEnd(dp(2));
        row.addView(glyph,bounds);
        return glyph;
    }

    private void updateTransferLabel(){
        SyncEngine.DownloadProgress progress=engine.activeDownload();
        if(transferLabel==null || progress==null)return;
        transferLabel.setText(progress.transport()==SyncEngine.Transport.PREPARING_WIFI?"Preparing Wi-Fi…":progress.percent());
        if(transferProgress!=null){
            transferProgress.setIndeterminate(progress.percent().isEmpty());
            if(!progress.percent().isEmpty())transferProgress.setProgress(Integer.parseInt(progress.percent().replace("%","")));
        }
    }

    private record DownloadTile(String id,View row,String description,TextView percent,ImageView transport){}
    private DownloadTile downloadTile;
    private void updateDownloadLabel(){
        if(downloadTile==null)return;
        SyncEngine.DownloadProgress progress=engine.downloadProgress(downloadTile.id());
        String percent=progress==null?"":progress.percent();
        downloadTile.percent().setText(percent);
        downloadTile.percent().setVisibility(transferLabel!=null || percent.isEmpty()?View.GONE:View.VISIBLE);
        ImageView icon=downloadTile.transport();
        icon.setVisibility(progress==null || progress.transport()==SyncEngine.Transport.PREPARING_WIFI?View.GONE:View.VISIBLE);
        if(progress!=null){
            icon.setImageResource(progress.transport()==SyncEngine.Transport.WIFI?R.drawable.ic_wifi:R.drawable.ic_bluetooth);
        }
        downloadTile.row().setContentDescription(downloadTile.description()+
            (progress==null?"":". "+(progress.transport()==SyncEngine.Transport.PREPARING_WIFI?progress.transport().label:percent+" over "+progress.transport().label)));
    }

    private void recordingActions(View anchor,Recording selected){
        Recording r=store.recording(selected.id);
        if(r==null)return;
        String processing=store.processingStatus(r.id);
        boolean downloadFailed=r.localPath==null && "failed".equals(r.state);
        boolean failed=downloadFailed || (processing!=null && processing.contains("needs attention"));
        PopupMenu menu=new PopupMenu(this,anchor);
        new ProcessingSettings(this,store).addRecordingActions(menu,r);
        if("downloading".equals(r.state) || "pending".equals(r.state)){
            menu.getMenu().add("Download connection settings").setOnMenuItemClickListener(m->{
                settingsScreen=true;
                render();
                return true;
            });
        }
        menu.getMenu().add("Delete…").setOnMenuItemClickListener(m->{chooseDeletion(r);return true;});
        if(failed)menu.getMenu().add(downloadFailed?"Retry download":
            "Transcription needs attention".equals(processing)?"Retry transcription":"Retry delivery").setOnMenuItemClickListener(m->{
            if(!downloadFailed && "Transcription needs attention".equals(processing)){
                try{
                    if(!new ProviderBook(this,store).hasTranscriptionProfile(r.id)){
                        new ProcessingSettings(this,store).rerun(r);
                        return true;
                    }
                }catch(Exception e){toast("Unable to read transcription settings");return true;}
            }
            if("Agent delivery needs attention".equals(processing)){
                if(store.retryDelivery(r.id,false,false)){
                    ProcessingWorker.queueReviewed(this,r.id);
                    ProcessingWorker.updates.setValue(r.id);
                }
            }else if(!downloadFailed){store.getWritableDatabase().execSQL("UPDATE processing SET error=NULL WHERE id=?",new Object[]{r.id});ProcessingWorker.queueReviewed(this,r.id);}
            else engine.retry(r.id);
            return true;
        });
        menu.show();
    }
    private String deletionIdentity(Recording r){
        String name=r.title.isBlank()?(r.device.equals("phone")?"Phone recording":"Pocket recording"):r.title;
        return name+" · "+RecordingPresentation.duration(r.durationSeconds)+"\n"+
            recordingTime(r)+" · "+audioLocation(r);
    }

    private void chooseDeletion(Recording r){
        LinearLayout choices=dialogActions();
        choices.addView(text(deletionIdentity(r),16,ink));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Delete recording?").setView(choices).create();
        if(r.localPath!=null)choices.addView(dialogButton("Remove audio from phone",false,()->{
            dialog.dismiss();confirmDeleteScope(r,true);
        }));
        choices.addView(dialogButton("Delete recording from phone",false,()->{dialog.dismiss();confirmDeleteScope(r,false);}));
        if(r.onPocket){
            for(boolean both:new boolean[]{false,true}){
                String label=both?"Delete from both":"Delete Pocket original";
                choices.addView(dialogButton(label,false,()->{
                    dialog.dismiss();
                    String impact=both?"Permanently removes the Pocket original and the recording, audio, notes, transcript and summary on this phone."
                        :"Permanently removes the original audio from the recorder. Keeps this phone’s library entry and any downloaded audio.";
                    confirmRemoval(label+"?",deletionIdentity(r)+"\n\n"+impact,"Cancel",label,()->{
                        if(both)stopPlayback();
                        runDeletion(r,both,false,false);
                    });
                }));
            }
        }
        choices.addView(dialogButton("Cancel",false,dialog::dismiss));
        dialog.show();
    }

    private void runDeletion(Recording r,boolean both,boolean checkOnly,boolean phoneOnly){
        String title=phoneOnly?"Deleting from phone…":checkOnly?"Checking Pocket…":both?"Deleting from both…":"Deleting from Pocket…";
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setMessage(deletionIdentity(r))
            .setPositiveButton("Close",null).setNeutralButton("Retry",null).show();
        Button retry=dialog.getButton(AlertDialog.BUTTON_NEUTRAL);
        retry.setVisibility(View.GONE);
        java.util.function.BiConsumer<String,String> finish=(message,action)->{
            store.deletionResult(r.id,message,action);
            runOnUiThread(()->{
                if(isFinishing() || isDestroyed())return;
                refreshScreen();
                if(!dialog.isShowing())return;
                dialog.setTitle("Deletion result");
                dialog.setMessage(message);
                if(action!=null){
                    retry.setVisibility(View.VISIBLE);
                    retry.setText(recoveryLabel(action));
                    retry.setOnClickListener(v->{dialog.dismiss();recoverDeletion(r,action);});
                }
            });
        };
        Runnable removePhone=()->engine.deleteLibrary(r,false,deleted->finish.accept(deleted?
            "Deleted from phone and Pocket.":"Deleted from Pocket. Phone cleanup failed. If a delivery is active, wait for it to finish.",deleted?null:"phone"));
        if(phoneOnly){removePhone.run();return;}
        engine.deleteFromPocket(r,checkOnly,error->{
            if(error!=null){finish.accept(error+" The library entry was kept.",both?"checkBoth":"check");return;}
            if(both && !checkOnly){removePhone.run();return;}
            finish.accept(both?"Deleted from Pocket. The phone entry is still available.":"Original removed from Pocket. The phone library entry was kept.",both?"phone":null);
        });
    }

    private String recoveryLabel(String action){
        return "phone".equals(action)?"Retry phone deletion":"Check Pocket again";
    }
    private void recoverDeletion(Recording r,String action){
        boolean phone="phone".equals(action);
        if(phone){
            confirmRemoval("Delete recording from phone?",deletionIdentity(r)+"\n\nRemoves the library entry and its saved contents.",
                "Cancel","Delete from phone",()->{stopPlayback();runDeletion(r,true,false,true);});
        }else runDeletion(r,"checkBoth".equals(action),true,false);
    }

    private LinearLayout dialogActions(){
        LinearLayout actions=column();
        actions.setPadding(dp(20),dp(12),dp(20),dp(16));
        return actions;
    }

    private Button dialogButton(String label,boolean destructive,Runnable action){
        Button choice=button(label,action);
        int color=destructive?getColor(R.color.pocket_error):accent;
        GradientDrawable shape=background(destructive?color:surface,12);
        shape.setStroke(dp(1),color);
        choice.setTextColor(destructive?Color.WHITE:color);
        choice.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(destructive?0x36ffffff:0x18000000),shape,null));
        return choice;
    }

    private void confirmRemoval(String title,String message,String keep,String remove,Runnable confirmed){
        LinearLayout actions=dialogActions();
        actions.addView(text(message,16,ink));
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle(title).setView(actions).create();
        actions.addView(dialogButton(keep,false,dialog::dismiss));
        actions.addView(dialogButton(remove,true,()->{dialog.dismiss();confirmed.run();}));
        dialog.show();
    }
    private void confirmDeleteScope(Recording r,boolean audioOnly){
        String impact=audioOnly?"Removes playback audio and stops unfinished transcription. Keeps the title, notes and any transcript already saved.":"Removes the library entry, audio, notes and transcript from this phone and cancels its transcription and summary.";
        confirmRemoval(audioOnly?"Remove audio from phone?":"Delete recording from phone?",
            deletionIdentity(r)+"\n\n"+impact+(r.onPocket?" The original stays on Pocket.":""),"Cancel","Delete",()->{
                stopPlayback();engine.deleteLibrary(r,audioOnly,ok->runOnUiThread(()->{
                    toast(ok?(audioOnly?"Audio deleted":"Recording deleted"):"Could not delete. Check for an active delivery and try again.");refreshScreen();
                }));
            });
    }
    private void pausePhone(){
        PhoneCaptureService capture=PhoneCaptureService.session.getValue();
        if(capture!=null)commandPhone(capture.paused?"resume":"pause");
    }

    private Button segment(LinearLayout row, String name, boolean selected, Runnable action) {
        Button button=button(name,action);
        button.setSelected(selected);
        button.setTextSize(13);
        button.setPadding(dp(4),dp(4),dp(4),dp(4));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);
        params.setMargins(dp(2),0,dp(2),0);
        row.addView(button,params);
        return button;
    }

    private void sourceOption(LinearLayout row,String name,boolean phone) {
        boolean selected=phoneSource==phone;
        Button option=segment(row,name,selected,()->source(phone));
        if(selected) {
            option.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.pocket_source_selected)));
            option.setTypeface(null,Typeface.BOLD);
        }
    }

    private void source(boolean phone) {
        phoneSource=phone;
        getPreferences(MODE_PRIVATE).edit().putBoolean("phone_source",phone).apply();
        renderRecordings();
    }

    private void filter(LinearLayout row,String name,boolean selected,int value) {
        Button option=segment(row,name,selected,()->{
            attentionOnly=value==1;
            deliveredOnly=value==2;
            renderRecordings();
        });
        if(selected)primary(option);
    }

    private void pocketControl(PocketBleClient.Control action) {
        withPermission(()->{
            if(controlPending)return;
            controlPending=true;
            renderRecordings();
            engine.control(action,error->runOnUiThread(()->{
                controlPending=false;
                if(error!=null)toast(error);
                renderRecordings();
            }));
        });
    }

    private void addCaptureAction(LinearLayout row,Button button,int resource,boolean primaryAction){
        if(primaryAction)primary(button);
        else button.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x18000000),background(surface,12),null));
        var icon=getDrawable(resource).mutate();
        icon.setTint(primaryAction?Color.WHITE:ink);
        icon.setBounds(0,0,dp(28),dp(28));
        button.setTextColor(primaryAction?Color.WHITE:ink);
        button.setTextSize(14);
        button.setGravity(Gravity.CENTER);
        button.setCompoundDrawables(null,icon,null,null);
        button.setCompoundDrawablePadding(dp(2));
        button.setPadding(dp(4),dp(7),dp(4),dp(6));
        button.setMinimumHeight(dp(64));
        // The centered row wraps its contents. Share any shortfall on narrow screens.
        LinearLayout.LayoutParams layout=new LinearLayout.LayoutParams(dp(80),-2,1);
        if(row.getChildCount()>0)layout.setMarginStart(dp(16));
        row.addView(button,layout);
    }

    private void captureControls(LinearLayout hero) {
        hero.setGravity(Gravity.CENTER_HORIZONTAL);
        PhoneCaptureService capture=PhoneCaptureService.session.getValue();
        boolean active=phoneSource ? capture!=null : engine.recordingActive();
        if(!active && !controlPending) {
            LinearLayout sources=new LinearLayout(this);
            sourceOption(sources,"Pocket",false);
            sourceOption(sources,"This phone",true);
            hero.addView(sources,new LinearLayout.LayoutParams(-1,-2));
        }
        if(active) {
            boolean paused=phoneSource ? capture.paused : engine.lastControl==PocketBleClient.Control.PAUSE;
            long elapsed=phoneSource ? capture.duration() : engine.captureDurationMillis();
            String label=phoneSource?"Recording on this phone":"Recording on Pocket";
            if(paused)label=phoneSource?"Phone recording paused":"Pocket recording paused";
            if(!phoneSource && engine.lastControl==null)label="Pocket is active";
            captureTitle(hero,label);
            if(phoneSource && capture.live!=null)hero.addView(text(capture.live.remote()?"Audio sent to remote transcription during capture":"Transcribing on this phone during capture",14,muted));
            if(elapsed>=0) {
                Chronometer timer=new Chronometer(this);
                timer.setBase(SystemClock.elapsedRealtime()-elapsed);
                timer.setGravity(Gravity.CENTER);
                timer.setTextSize(32);
                timer.setTextColor(ink);
                if(!paused)timer.start();
                hero.addView(timer);
            }
            if(phoneSource && waveform!=null){
                if(waveform.getParent() instanceof ViewGroup parent)parent.removeView(waveform);
                waveform.paused(capture.paused);
                hero.addView(waveform,new LinearLayout.LayoutParams(-1,dp(44)));
            }
            boolean unknown=!phoneSource && engine.lastControl==null;
            if(unknown)hero.addView(text("Recording or paused · choose an action",14,muted));
            Button pause=button(paused?"Resume":"Pause",()->{
                if(phoneSource)pausePhone();
                else pocketControl(paused?PocketBleClient.Control.RESUME:PocketBleClient.Control.PAUSE);
            });
            Button stop=button("Save",()->{if(phoneSource)stopPhone();else pocketControl(PocketBleClient.Control.STOP);});
            stop.setContentDescription("Stop and save");
            pause.setEnabled(!controlPending);stop.setEnabled(!controlPending);
            LinearLayout actions=new LinearLayout(this);
            actions.setGravity(Gravity.CENTER);
            actions.setPadding(0,dp(8),0,0);
            if(phoneSource){
                Button discard=button("Discard",this::confirmDiscardPhone);
                discard.setContentDescription("Discard recording");
                addCaptureAction(actions,discard,R.drawable.ic_trash,false);
            }
            addCaptureAction(actions,pause,paused?R.drawable.ic_record_dot:R.drawable.ic_pause,false);
            if(unknown){
                Button resume=button("Resume",()->pocketControl(PocketBleClient.Control.RESUME));
                resume.setEnabled(!controlPending);
                addCaptureAction(actions,resume,R.drawable.ic_record_dot,false);
            }
            addCaptureAction(actions,stop,R.drawable.ic_stop,true);
            hero.addView(actions,new LinearLayout.LayoutParams(-2,-2));
            return;
        }
        if(!phoneSource && (engine.connecting() || !engine.connected())){
            boolean unpaired=settings.device().isBlank();
            boolean connecting=!unpaired && engine.connecting();
            captureTitle(hero,unpaired?"Connect your Pocket":connecting?"Connecting to Pocket…":"Pocket is out of reach");
            String hint=unpaired?"Turn on your recorder and keep it nearby.":connecting?
                "Attempt "+engine.connectionAttempt()+" of "+SyncEngine.MAX_ATTEMPTS:
                "Bring it nearby and wake it up.";
            if(!unpaired && !connecting){
                if(!hasPermissions())hint="Allow Nearby devices access to connect.";
                else if(getSystemService(BluetoothManager.class).getAdapter()==null || !getSystemService(BluetoothManager.class).getAdapter().isEnabled())hint="Turn on Bluetooth, then tap Reconnect.";
            }
            TextView help=text(hint,14,muted);
            help.setGravity(Gravity.CENTER);
            hero.addView(help);
            if(connecting)hero.addView(new ProgressBar(this),new LinearLayout.LayoutParams(dp(36),dp(36)));
            else{
                Button connect=button(unpaired?"Find Pocket":"Reconnect",()->withPermission(unpaired?this::scan:engine::syncNow));
                primary(connect);
                hero.addView(connect);
            }
            return;
        }
        ImageButton record=new ImageButton(this);
        record.setImageResource(R.drawable.ic_mic);
        record.setColorFilter(ink);
        GradientDrawable recordFace=background(getColor(R.color.pocket_wave),48);
        recordFace.setStroke(dp(2),ink);
        record.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x20000000),recordFace,null));
        String name=phoneSource?"Record on this phone":"Record on Pocket";
        record.setContentDescription(name);
        record.setEnabled(!controlPending);
        record.setOnClickListener(v->{if(phoneSource)startPhone();else pocketControl(PocketBleClient.Control.START);});
        LinearLayout.LayoutParams orb=new LinearLayout.LayoutParams(dp(78),dp(78));
        orb.setMargins(0,dp(8),0,dp(8));
        hero.addView(record,orb);
        captureTitle(hero,controlPending?"Waiting for Pocket…":name);
        if(!phoneSource){
            FrameLayout footer=new FrameLayout(this);
            long[] space=settings.storage();
            String info=space==null?"Connected":"Connected · "+formatBytes(space[0]*Protocol.STORAGE_UNIT_BYTES)+" free";
            TextView summary=text(info,14,muted);
            summary.setGravity(Gravity.CENTER);
            summary.setPadding(dp(44),0,dp(44),0);
            footer.addView(summary,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER));
            ImageButton check=new ImageButton(this);
            check.setImageResource(R.drawable.ic_refresh);
            check.setColorFilter(accent);
            check.setBackgroundColor(Color.TRANSPARENT);
            check.setContentDescription("Check for recordings");
            check.setVisibility(engine.transferring()?View.GONE:View.VISIBLE);
            check.setEnabled(!status.startsWith("Discovering"));
            check.setOnClickListener(v->withPermission(engine::syncNow));
            footer.addView(check,new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.END));
            hero.addView(footer,new LinearLayout.LayoutParams(-1,-2));
        }
    }

    private void captureTitle(LinearLayout hero,String label){
        TextView caption=text(label,18,ink);
        caption.setGravity(Gravity.CENTER);
        caption.setTypeface(Typeface.DEFAULT_BOLD);
        caption.setPadding(0,dp(12),0,dp(8));
        hero.addView(caption);
    }

    private void bulkActions(View anchor){
        PopupMenu menu=new PopupMenu(this,anchor);
        menu.getMenu().add(0,10,0,"Transfer history");
        if(!settingsScreen){
            menu.getMenu().add(0,0,1,settings.downloadsPaused()?"Resume downloads":"Download all new");
            if(!settings.downloadsPaused())menu.getMenu().add(0,11,2,engine.transferring()?"Pause after this recording":"Pause downloads");
            if(engine.transferring())menu.getMenu().add(0,12,2,"Stop downloads now");
            menu.getMenu().add(0,2,3,"Retry failed transfers");
            menu.getMenu().add(0,13,3,settings.transcriptionPaused()?"Resume transcription queue":"Pause transcription after this chunk");
            menu.getMenu().add(0,14,3,settings.summaryPaused()?"Resume summary queue":"Pause new summaries");
            SubMenu manage=menu.getMenu().addSubMenu(0,20,4,"Manage recordings");
            manage.add(0,3,0,"Delete delivered from Pocket");
            manage.add(0,4,1,"Delete all listed from Pocket");
            manage.add(0,5,2,"Remove delivered phone copies");
        }
        menu.setOnMenuItemClickListener(item->{if(item.hasSubMenu())return false;if(item.getItemId()==10){history();return true;}runBulk(item.getItemId());return true;});menu.show();
    }
    private void runBulk(int which){
            if(which==13){
                settings.transcriptionPaused(!settings.transcriptionPaused());
                if(!settings.transcriptionPaused())store.resumeTranscriptionQueue();
                toast(settings.transcriptionPaused()?"Transcription pauses after the current audio chunk":"Transcription queue resumed");
                refreshScreen();return;
            }
            if(which==14){
                settings.summaryPaused(!settings.summaryPaused());
                if(!settings.summaryPaused())SummaryWorker.schedule(this,store,androidx.work.ExistingWorkPolicy.APPEND_OR_REPLACE);
                toast(settings.summaryPaused()?"Summary queue paused. Active summaries can finish.":"Summary queue resumed");
                refreshScreen();return;
            }
            if(which==11 || which==12){engine.pauseDownloads(which==12);return;}
            if(which==0){withPermission(engine::resumeDownloads);toast("New recordings will download automatically");return;}
            List<String> ids=new ArrayList<>();int undelivered=0;
            for(Recording r:store.recordings()){
                boolean selected=which==2?(r.localPath==null && r.state.equals("failed")):which==5?r.localPath!=null&&r.delivered():RecordingPresentation.pocketDeletion(r,settings.device(),which==3);
                if(selected){ids.add(r.id);if(!r.delivered())undelivered++;}
            }
            if(ids.isEmpty()){toast("No eligible recordings");return;}
            String action=which==2?"retry":which==5?"clean":"delete";
            String message=which==2?"Retry "+ids.size()+" failed transfers. Existing destinations are kept.":which==5?"Remove "+ids.size()+" delivered playback copies from this phone. Pocket originals and delivery history are kept.":"Permanently delete "+ids.size()+" listed originals from the selected Pocket. This cannot be undone. Newly discovered recordings are not included.\n\n"+undelivered+" have no confirmed delivery."+(undelivered>0?" You may lose recordings that have no other copy.":"");
            if(which<3){engine.bulk(action,ids,null);toast(ids.size()+" downloads queued");return;}
            new AlertDialog.Builder(this).setTitle(which>=3&&which<=4?"Delete Pocket originals?":"Confirm bulk action").setMessage(message+"\n\nDeletion takes priority over downloads. Keep the app open.").setNegativeButton("Cancel",null).setPositiveButton(action.equals("delete")?"Delete "+ids.size()+" originals":"Continue",(d,w)->{engine.bulk(action,ids,action.equals("delete")?messageText->runOnUiThread(()->{
                    if(!isFinishing() && !isDestroyed())new AlertDialog.Builder(this).setTitle("Pocket deletion result").setMessage(messageText).setPositiveButton("Close",null).show();
                }):null);toast("Clearing selected recordings");}).show();
    }
    private void showPocketStorage(LinearLayout parent){
        if(settings.device().isBlank())return;
        long[] space=settings.storage();
        if(space==null){parent.addView(text("Pocket storage · unavailable until checked",12,muted));return;}
        long used=space[1]-space[0];int percent=(int)Math.round(100.0*used/space[1]);
        parent.addView(text(String.format(Locale.US,"Pocket storage · %.1f%% full",100.0*used/space[1]),13,percent>=90?getColor(R.color.pocket_error):muted));
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);bar.setMax(100);bar.setProgress(percent);bar.setProgressTintList(android.content.res.ColorStateList.valueOf(percent>=90?getColor(R.color.pocket_error):muted));bar.setContentDescription("Pocket storage "+percent+" percent full");parent.addView(bar,new LinearLayout.LayoutParams(-1,dp(3)));
        parent.addView(text(formatBytes(used*Protocol.STORAGE_UNIT_BYTES)+" used of "+formatBytes(space[1]*Protocol.STORAGE_UNIT_BYTES)+" · "+formatBytes(space[0]*Protocol.STORAGE_UNIT_BYTES)+" free",12,muted));
        parent.addView(text("Last checked "+DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(new Date(space[2])),12,muted));
    }
    private String label(String state){return state.substring(0,1).toUpperCase(Locale.US)+state.substring(1);}
    private String formatBytes(long bytes){return bytes>=1000000000?String.format(Locale.US,"%.1f GB",bytes/1000000000.0):bytes>=1000000?String.format(Locale.US,"%.1f MB",bytes/1000000.0):String.format(Locale.US,"%.1f KB",bytes/1000.0);}

    EditText field(LinearLayout group,String name,String value,boolean secret){TextView label=text(name,13,muted);group.addView(label);EditText e=new EditText(this);e.setId(View.generateViewId());label.setLabelFor(e.getId());e.setSingleLine(true);e.setTextSize(16);e.setTextColor(ink);e.setText(value);if(secret){e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);e.setSaveEnabled(false);e.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);}else e.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);group.addView(e,new LinearLayout.LayoutParams(-1,dp(52)));return e;}
    private boolean hasBinding(){try{return secrets.get("binding:"+settings.device())!=null||secrets.get("pocket_binding")!=null;}catch(Exception e){return false;}}
    private void saveRecorder(String address,String key){engine.recorder(address,key,error->runOnUiThread(()->{if(error==null){toast("Pocket saved. Connecting…");if(settingsScreen)renderSettings();}else{if(recorderFeedback!=null)recorderFeedback.setText(error);toast(error);}}));}
    private boolean locationEnabled() {
        return getPreferences(MODE_PRIVATE).getBoolean("capture_location", false)
            && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)==PackageManager.PERMISSION_GRANTED;
    }
    private void setLocation(boolean enabled) {
        getPreferences(MODE_PRIVATE).edit().putBoolean("capture_location",enabled).apply();
        if (enabled) store.location.start();
        else { store.location.stop(); store.location.forget(); }
    }
    @Override protected void onResume(){super.onResume();if(settingsScreen && content!=null)renderSettings();}
    private void renderSettings(){content.removeAllViews();
        LinearLayout recorder=card();title(recorder,"Pocket",19);showPocketStorage(recorder);recorderFeedback=text(settings.device().isBlank()?"No recorder selected":"Recorder saved · up to 3 connection attempts when you open the app",14,muted);recorder.addView(recorderFeedback);recorder.addView(button(settings.device().isBlank()?"Find Pocket":"Change recorder",()->withPermission(this::scan)));
        LinearLayout advanced=column();advanced.setVisibility(View.GONE);deviceInput=field(advanced,"Recorder address",settings.device(),false);bindingInput=field(advanced,hasBinding()?"Binding key saved · leave blank to keep it":"Binding key","",true);advanced.addView(button("Save recorder",()->withPermission(()->saveRecorder(deviceInput.getText().toString().trim().toUpperCase(Locale.US),bindingInput.getText().toString().trim()))));Button details=button("Device details",()->{advanced.setVisibility(advanced.getVisibility()==View.VISIBLE?View.GONE:View.VISIBLE);});details.setBackgroundColor(Color.TRANSPARENT);recorder.addView(details);recorder.addView(advanced);
        Switch fast=new Switch(this);fast.setText("Prefer Wi-Fi downloads");fast.setTextSize(15);fast.setTextColor(ink);fast.setMinHeight(dp(56));fast.setChecked(settings.preferWifi());fast.setThumbTintList(new android.content.res.ColorStateList(new int[][]{new int[]{android.R.attr.state_checked},new int[]{}},new int[]{accent,0xff999faa}));fast.setOnCheckedChangeListener((v,on)->{settings.preferWifi(on);if(on)permission();});recorder.addView(fast);recorder.addView(text("Falls back to Bluetooth if Wi-Fi is unavailable. Some VPNs can interrupt the direct connection to Pocket.",13,muted));

        LinearLayout storage=column();recorder.addView(storage);title(storage,"Storage",19);long used=0;for(Recording r:store.recordings())if(r.localPath!=null)used+=new File(r.localPath).length();storageUsage=text(formatBytes(used)+" on this phone",15,ink);storage.addView(storageUsage);storage.addView(text("Local audio is removed 7 days after delivery. Audio that hasn’t been delivered is always kept.",14,muted));storage.addView(button("Free up delivered audio",()->new AlertDialog.Builder(this).setTitle("Remove delivered local audio?").setMessage("This removes playback copies from this phone. Pocket originals and delivery history are kept.").setNegativeButton("Cancel",null).setPositiveButton("Remove local copies",(dialog,which)->{for(Recording r:store.recordings())engine.cleanOne(r);toast("Cleanup queued");}).show()));
        LinearLayout processing=card();title(processing,"Transcription",19);new ProcessingSettings(this,store).settings(processing);
        LinearLayout summaries=card();title(summaries,"Summaries",19);new ProcessingSettings(this,store).summarySettings(summaries);
        LinearLayout agents=card();title(agents,"Agent",19);new ProcessingSettings(this,store).agents(agents);
        Switch location = new Switch(this);
        location.setText("Share approximate recording location with agent");
        location.setChecked(locationEnabled());
        location.setOnCheckedChangeListener((view,enabled) -> {
            if (enabled && checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION)!=PackageManager.PERMISSION_GRANTED)
                requestPermissions(new String[]{Manifest.permission.ACCESS_COARSE_LOCATION},12);
            else setLocation(enabled);
        });
        agents.addView(location);

        content.addView(button("Open-source licenses",()->LicenseDialog.show(this)));
        content.addView(text("Open Pocket · Your recorder, without a subscription.",12,muted));}
    private void updateStorage(){if(storageUsage==null)return;long used=0;for(Recording r:store.recordings())if(r.localPath!=null)used+=new File(r.localPath).length();storageUsage.setText(formatBytes(used)+" on this phone");}
    private String recordingStatus(Recording r,String processing){
        if("audio_removed".equals(r.state))return processing==null?"Audio removed":processing;
        if(processing!=null && (r.localPath!=null || r.delivered()))return processing;
        if(r.localPath!=null)return "Saved on phone";
        if(r.state.equals("delivered"))return "Local audio removed";
        return r.state.equals("failed")?"Download failed · Pocket → phone":label(r.state);
    }
    void syncRequestedRecording(){
        withPermission(engine::syncNow);
        toast("Queued. Connect the original Pocket to download the audio.");
        refreshScreen();
    }
    private String recordingCaption(Recording recording,String captured){
        return recording.category==null?captured:recording.category+" · "+captured;
    }

    private void detailIdentity(LinearLayout group,String id){
        Recording current=store.recording(id);
        group.removeAllViews();
        if(current==null)return;
        String fallback=current.device.equals("phone")?"Phone recording":"Pocket recording";
        String name=current.title.isBlank()?fallback:current.title;
        String context=store.recordingContext(id);
        TextView title=text(name,22,ink);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        TextView note=text(context.isBlank()?"Add context":context,15,muted);
        group.addView(title);
        group.addView(note);
        title.setContentDescription(name+". Edit recording name");
        note.setContentDescription(context.isBlank()?"Add recording context":context+". Edit context");
        title.setFocusable(true);
        note.setFocusable(true);
        View.OnClickListener edit=source->{
            group.removeAllViews();
            EditText nameField=field(group,"Recording name",current.title,false);
            nameField.setHint(fallback);
            EditText contextField=field(group,"Context",context,false);
            contextField.setSingleLine(false);
            contextField.setMinLines(2);
            contextField.setMaxLines(5);
            contextField.setLayoutParams(new LinearLayout.LayoutParams(-1,-2));
            LinearLayout controls=new LinearLayout(this);
            group.addView(controls);
            Button save=button("Save",()->{
                String edited=nameField.getText().toString().trim();
                String storedTitle=edited.equals(current.title)?store.title(id):edited;
                store.editRecording(id,storedTitle,contextField.getText().toString().trim());
                detailIdentity(group,id);
                refreshScreen();
            });
            controls.addView(save,new LinearLayout.LayoutParams(0,-2,1));
            controls.addView(button("Cancel",()->detailIdentity(group,id)),new LinearLayout.LayoutParams(0,-2,1));
            EditText input=source==title?nameField:contextField;
            input.requestFocus();
            input.setSelection(input.length());
            input.post(()->getSystemService(android.view.inputmethod.InputMethodManager.class)
                .showSoftInput(input,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT));
        };
        title.setOnClickListener(edit);
        note.setOnClickListener(edit);
    }

    private void deliveryIssue(LinearLayout panel,String id){
        panel.removeAllViews();
        String stage,progress,reason;
        boolean failed;
        try(var c=store.getReadableDatabase().rawQuery(
                "SELECT stage,progress,delivery_issue,error IS NOT NULL FROM processing WHERE id=?",new String[]{id})){
            if(!c.moveToFirst())return;
            stage=c.getString(0);progress=c.getString(1);reason=c.getString(2);failed=c.getInt(3)!=0;
        }
        boolean uncertain="done".equals(stage) && "Delivery uncertain · check Muse".equals(progress);
        boolean waiting="route".equals(stage) && !failed && "Waiting to retry agent delivery".equals(progress);
        if("manual_send".equals(stage)){
            panel.addView(text("Waiting for Muse to confirm delivery",16,muted));
            return;
        }
        if(!uncertain && !waiting && !("route".equals(stage) && failed)){
            if("route".equals(stage))panel.addView(text(ProcessingWorker.isSending(id)?"Sending to the agent":"Agent delivery queued",16,muted));
            if("done".equals(stage) && "Transcript delivered".equals(progress))panel.addView(text("Transcript delivered",16,muted));
            return;
        }
        title(panel,uncertain?"Muse delivery unconfirmed":waiting?"Agent delivery will retry":"Couldn’t send to the agent",18);
        if(uncertain)reason="Open Pocket didn’t get a confirmation from Muse. Check your Muse chat to see whether the transcript arrived.";
        if(reason==null)reason="The earlier attempt did not save a detailed reason. Check your agent connection and destination settings.";
        panel.addView(text(reason,15,ink));
        Runnable retry=()->{
            if(store.retryDelivery(id,uncertain,waiting)){
                if(waiting)ProcessingWorker.retryWaitingDelivery(this,id);
                else ProcessingWorker.queueReviewed(this,id);
                ProcessingWorker.updates.setValue(id);
                toast("Retry queued");
            }else toast("Delivery status changed. Reopen the recording.");
        };
        panel.addView(button("Retry delivery",()->confirmResend(uncertain,retry)));
        boolean paired=uncertain;
        try{paired=paired || ProviderBook.PAIRED_MUSE.equals(new ProviderBook(this,store).recordingOptions(id).optString("agent"));}
        catch(Exception ignored){}
        if(paired)panel.addView(button("Check Muse connection",()->startActivity(new Intent(this,MusePairActivity.class))));
        if(!waiting)panel.addView(button("Fix destination",()->confirmResend(uncertain,
            ()->new ProcessingSettings(this,store).repairDestination(id))));
    }

    void confirmResend(boolean uncertain,Runnable action){
        if(!uncertain){action.run();return;}
        new AlertDialog.Builder(this).setTitle("Already checked your Muse chat?")
            .setMessage("If the transcript is already there, sending again can create a duplicate.")
            .setNegativeButton("Cancel",null).setPositiveButton("It’s missing, continue",(dialog,which)->action.run()).show();
    }

    private void readTranscript(Recording recording){
        LinearLayout body=column();body.setPadding(dp(24),dp(12),dp(24),dp(24));
        LinearLayout identity=column();
        body.addView(identity);
        detailIdentity(identity,recording.id);
        body.addView(text(recordingCaption(recording,recordingTime(recording))+" · "+RecordingPresentation.duration(recording.durationSeconds),14,muted));
        TextView storage=text(audioLocation(recording),14,muted);
        body.addView(storage);
        LinearLayout deletion=column();
        body.addView(deletion);
        LinearLayout delivery=column();
        body.addView(delivery);
        if(recording.localPath!=null){
            Button playback=new Button(this);
            playback.setAllCaps(false);
            playback.setText("Play recording");
            playback.setOnClickListener(v->togglePlayback(recording,playback));
            body.addView(playback);
        }
        Button actions=new Button(this);
        actions.setText("Recording actions");
        actions.setAllCaps(false);
        actions.setOnClickListener(v->recordingActions(v,recording));
        body.addView(actions);
        LinearLayout details=column();body.addView(details);
        TextView progressLabel=text("",16,ink);
        ProgressBar bar=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);
        bar.setMax(100);
        details.addView(progressLabel);details.addView(bar,new LinearLayout.LayoutParams(-1,dp(8)));
        TextView partial=text("",17,ink);partial.setTextIsSelectable(true);details.addView(partial);
        ScrollView scroll=new ScrollView(this);scroll.addView(body);
        AlertDialog dialog=new AlertDialog.Builder(this).setView(scroll).setPositiveButton("Close",null).create();
        androidx.lifecycle.Observer<String> observer=new androidx.lifecycle.Observer<>(){
            private int lastChunks=-1;
            private boolean wasTranscribing;
            private String lastState;
            @Override public void onChanged(String ignored){
                String state=detailsState(recording.id);
                if(java.util.Objects.equals(lastState,state))return;
                lastState=state;
                Recording current=store.recording(recording.id);
                if(current==null){dialog.dismiss();return;}
                storage.setText(audioLocation(current));
                deletion.removeAllViews();
                if(current.deletionMessage!=null){
                    deletion.addView(text(current.deletionMessage,15,ink));
                    if(current.deletionAction!=null)deletion.addView(button(recoveryLabel(current.deletionAction),()->recoverDeletion(current,current.deletionAction)));
                }
                if(current!=null && current.localPath==null && ("pending".equals(current.state)
                        || "downloading".equals(current.state) || "failed".equals(current.state))){
                    details.removeAllViews();
                    if("failed".equals(current.state)){
                        title(details,"Download failed",18);
                        details.addView(text(RecordingPresentation.failureHelp(current),16,ink));
                        details.addView(button("Retry download",()->engine.retry(recording.id)));
                    }else {
                        SyncEngine.DownloadProgress progress=engine.downloadProgress(current.id);
                        details.addView(text(progress==null?recordingStatus(current,null):(progress.transport()==SyncEngine.Transport.PREPARING_WIFI?"Preparing Wi-Fi":engine.batchLabel()+" · "+progress.transport().label+(progress.percent().isEmpty()?"":" · "+progress.percent())),16,ink));
                        if(progress!=null && progress.transport()==SyncEngine.Transport.BLUETOOTH){
                            String message=engine.switchMessage();
                            if(message!=null)details.addView(text(message,14,ink));
                            details.addView(button("Switch to Wi-Fi",()->switchWifi(current.id)));
                        }
                    }
                    return;
                }
                try(var c=store.getReadableDatabase().rawQuery("SELECT stage,chunks,rerun_draft IS NOT NULL,error,profile,CASE WHEN rerun_draft IS NOT NULL THEN draft_ends ELSE transcript_ends END FROM processing WHERE id=?",new String[]{recording.id})){
                    if(c.moveToFirst() && "transcribe".equals(c.getString(0))){
                        if(!c.isNull(3)){
                            details.removeAllViews();
                            title(details,"Transcription failed",18);
                            String reason=c.getString(3);
                            details.addView(text(reason==null || reason.isBlank() || "Transcription needs attention".equals(reason)?
                                "The earlier attempt did not save a detailed reason. Check your transcription settings and retry.":reason,15,ink));
                            details.addView(button("Retry transcription",()->retryTranscription(recording.id)));
                            if(c.getInt(2)!=0) addPreviousTranscript(details,recording.id);
                            return;
                        }
                        if(progressLabel.getParent()==null){
                            details.removeAllViews();
                            details.addView(progressLabel);details.addView(bar,new LinearLayout.LayoutParams(-1,dp(8)));details.addView(partial);
                            lastChunks=-1;
                        }
                        wasTranscribing=true;
                        int chunks=c.getInt(1);
                        int chunkSeconds=30;
                        try { chunkSeconds=ProcessingWorker.uploadSeconds(new org.json.JSONObject(new SecureStore(MainActivity.this).get("processing:"+c.getString(4)))); }
                        catch(Exception missingProfile) {}
                        long seconds=Math.min(recording.durationSeconds,TranscriptReader.completedSeconds(c.getString(5),chunks,chunkSeconds));
                        int percent=RecordingPresentation.transcriptionPercentSeconds(seconds,recording.durationSeconds);
                        String status=store.processingStatus(recording.id);
                        if(status.startsWith("Transcribing"))status=c.getInt(2)!=0?"Transcribing again":"Transcribing";
                        String measure=percent<0?"":" · "+percent+"%";
                        if(status.startsWith("Downloading model"))measure="";
                        progressLabel.setText(status+measure+(percent>=0?"\n"+RecordingPresentation.duration(seconds)+" of "+RecordingPresentation.duration(recording.durationSeconds): ""));
                        bar.setIndeterminate(percent<0);
                        if(percent>=0)bar.setProgress(percent);
                        if(lastChunks<0 && c.getInt(2)!=0){
                            addPreviousTranscript(details,recording.id);
                        }
                        if(chunks!=lastChunks){
                            lastChunks=chunks;
                            try(var t=store.getReadableDatabase().rawQuery("SELECT coalesce(rerun_draft,transcript), CASE WHEN rerun_draft IS NULL THEN transcript_ends ELSE draft_ends END FROM processing WHERE id=?",new String[]{recording.id})){
                                if(t.moveToFirst())partial.setText(TranscriptReader.format(t.getString(0),t.getString(1)));
                            }
                        }
                        return;
                    }
                }
                details.removeAllViews();
                if(wasTranscribing && store.recording(recording.id)!=null && store.processingStatus(recording.id)!=null
                        && store.processingStatus(recording.id).startsWith("Transcribed"))
                    details.addView(text("Transcribed · 100%",16,ink));
                showTranscript(details,recording);
            }
        };
        androidx.lifecycle.Observer<String> deliveryObserver=new androidx.lifecycle.Observer<>(){
            private String lastState;
            @Override public void onChanged(String id){
                if(!recording.id.equals(id))return;
                String state=detailsState(id);
                if(java.util.Objects.equals(lastState,state))return;
                lastState=state;
                deliveryIssue(delivery,id);
            }
        };
        deliveryObserver.onChanged(recording.id);
        ProcessingWorker.updates.observeForever(deliveryObserver);
        android.os.Handler detailHandler=new android.os.Handler(android.os.Looper.getMainLooper());
        Runnable refreshDetails=new Runnable(){
            @Override public void run(){
                observer.onChanged(recording.id);
                deliveryObserver.onChanged(recording.id);
                if(dialog.isShowing())detailHandler.postDelayed(this,1000);
            }
        };
        dialog.setOnDismissListener(d->{
            detailHandler.removeCallbacks(refreshDetails);
            ProcessingWorker.updates.removeObserver(deliveryObserver);
            ProcessingWorker.updates.removeObserver(observer);
            stopPlayback();
        });
        dialog.show();
        // The name and context editors are added after AlertDialog inspects its initial content.
        dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
            | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
        ProcessingWorker.updates.observeForever(observer);
        detailHandler.post(refreshDetails);
    }

    // Poll transfer state as well as worker updates, but leave unchanged views intact.
    private String detailsState(String id){
        StringBuilder state=new StringBuilder();
        try(var c=store.getReadableDatabase().rawQuery("SELECT r.state,r.local_path,r.error,r.on_pocket,r.deletion_message,r.deletion_action,p.stage,p.chunks,p.rerun_draft,p.error,p.progress,p.transcript,p.transcript_ends,p.summary,p.summary_profile,p.summary_error,p.summary_job,p.delivery_issue FROM recordings r LEFT JOIN processing p ON p.id=r.id WHERE r.id=?",new String[]{id})){
            if(c.moveToFirst()) for(int i=0;i<c.getColumnCount();i++){
                String value=c.getString(i);
                state.append(value==null?-1:value.length()).append(':');
                if(value!=null)state.append(value);
            }
        }
        return state.append(engine.downloadProgress(id)).append(engine.switchMessage()).append(ProcessingWorker.isTranscribing(id)).append(ProcessingWorker.isSending(id)).append(store.summaryStatus(id,false)).toString();
    }

    private void addPreviousTranscript(LinearLayout details,String id){
        details.addView(button("View previous transcript",()->{
            try(var t=store.getReadableDatabase().rawQuery("SELECT transcript,transcript_ends FROM processing WHERE id=?",new String[]{id})){
                if(t.moveToFirst())new AlertDialog.Builder(MainActivity.this).setTitle("Previous transcript")
                    .setMessage(TranscriptReader.format(t.getString(0),t.getString(1))).setPositiveButton("Close",null).show();
            }
        }));
    }

    private void retryTranscription(String id){
        Recording current=store.recording(id);
        if(current==null)return;
        try{
            if(!new ProviderBook(this,store).hasTranscriptionProfile(id)){
                new ProcessingSettings(this,store).rerun(current);
                return;
            }
            android.content.ContentValues values=new android.content.ContentValues();
            values.putNull("error");values.putNull("progress");
            if(store.getWritableDatabase().update("processing",values,"id=? AND stage='transcribe' AND error IS NOT NULL",new String[]{id})==1){
                ProcessingWorker.queueReviewed(this,id);
                ProcessingWorker.updates.setValue(id);
            }
        }catch(Exception e){toast("Unable to read transcription settings");}
    }

    private void showTranscript(LinearLayout body,Recording recording){
        try(android.database.Cursor c=store.getReadableDatabase().rawQuery("SELECT transcript,stage,rerun_draft IS NOT NULL,summary,summary_profile,summary_error,transcript_ends FROM processing WHERE id=?",new String[]{recording.id})){
            if(c.moveToFirst()&&!c.getString(0).isBlank()){
                String full=c.getString(0);
                boolean partial=!LocalSummary.available(c.getString(1),c.getInt(2)!=0);
                if(!partial && (settings.summaries() || !c.isNull(5))){
                    LinearLayout preview=column();
                    body.addView(preview);
                    if(!c.isNull(3) || !c.isNull(4)){
                        title(preview,"AI summary",19);
                        String value=c.getString(3);
                        String summaryError=c.getString(5);
                        TextView excerpt=text(value!=null?value:summaryError==null?store.summaryStatus(recording.id,false):
                            (summaryError.isBlank() || "Summary needs attention".equals(summaryError)?"The earlier attempt did not save a detailed reason. Check your summary provider settings and retry.":summaryError),16,ink);
                        excerpt.setTextIsSelectable(value!=null);
                        preview.addView(excerpt);
                        if(summaryError!=null)preview.addView(button("Retry AI summary",()->{
                            String revision=SummaryWorker.profile(store);
                            if(revision==null){toast("Choose a summary provider in Settings.");return;}
                            android.content.ContentValues values=new android.content.ContentValues();
                            values.put("summary_job",java.util.UUID.randomUUID().toString());
                            values.put("summary_profile",revision);values.putNull("summary_error");
                            if(store.getWritableDatabase().update("processing",values,"id=? AND summary_error IS NOT NULL",new String[]{recording.id})==1){
                                SummaryWorker.schedule(this,store);
                                ProcessingWorker.updates.setValue(recording.id);
                            }
                        }));
                    }else LocalSummary.compute(full,this,summary->{
                        if(!summary.isBlank() && !summary.equals(full.trim())){
                            title(preview,"Summary",19);
                            TextView excerpt=text(summary,16,ink);
                            excerpt.setTextIsSelectable(true);
                            preview.addView(excerpt);
                        }
                    });
                }
                title(body,partial?"Transcript so far":"Transcript",19);
                TextView transcript=text(TranscriptReader.format(full,c.getString(6)),17,ink);transcript.setLineSpacing(dp(3),1f);transcript.setTextIsSelectable(true);body.addView(transcript);
            }else{
                String status=store.processingStatus(recording.id);
                body.addView(text(status==null?"No transcript yet":status,16,muted));
            }
        }
    }
    private void history(){String value=String.join("\n\n",store.events());TextView v=text(value.isEmpty()?"No transfers yet.":value,14,ink);v.setPadding(dp(20),dp(10),dp(20),dp(10));ScrollView box=new ScrollView(this);box.addView(v);new AlertDialog.Builder(this).setTitle("Transfer history").setView(box).setPositiveButton("Close",null).show();}
    private Button playbackControl;
    private void togglePlayback(Recording recording,Button control){
        try{
            if(player!=null && playbackControl==control){
                if(player.isPlaying()){
                    player.pause();
                    control.setText("Resume playback");
                }else{
                    player.start();
                    control.setText("Pause playback");
                }
                return;
            }
            stopPlayback();
            if(!new File(recording.localPath).isFile()){
                toast("Local audio is unavailable");
                return;
            }
            engine.playing(recording.localPath);
            playbackControl=control;
            control.setEnabled(false);
            player=new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build());
            player.setDataSource(recording.localPath);
            player.setOnPreparedListener(prepared->{
                if(prepared!=player)return;
                prepared.start();
                control.setEnabled(true);
                control.setText("Pause playback");
            });
            player.setOnCompletionListener(finished->{if(finished==player)stopPlayback();});
            player.setOnErrorListener((failed,what,extra)->{
                if(failed==player){stopPlayback();toast("Unable to play this recording");}
                return true;
            });
            player.prepareAsync();
        }catch(Exception e){stopPlayback();toast("Unable to play this recording");}
    }
    private void stopPlayback(){
        if(player!=null){player.release();player=null;}
        if(playbackControl!=null){
            playbackControl.setText("Play recording");
            playbackControl.setEnabled(true);
            playbackControl=null;
        }
        if(engine!=null)engine.playing(null);
    }
    private void chooseRecorder(String address){
        try{
            if(secrets.get("binding:"+address)!=null||(address.equals(settings.device())&&hasBinding())){
                saveRecorder(address,"");return;
            }
        }catch(Exception e){toast("Saved credential unavailable");return;}
        new AlertDialog.Builder(this).setTitle("Connect this Pocket")
            .setMessage("For a new, unpaired recorder, create a private binding key on this phone. For a previously paired recorder, use its existing key.")
            .setPositiveButton("Pair new Pocket",(dialog,which)->engine.enroll(address,error->runOnUiThread(()->{
                if(error==null){toast("Pocket paired");settingsScreen=false;libraryScreen=false;phoneSource=false;getPreferences(MODE_PRIVATE).edit().putBoolean("phone_source",false).apply();render();}
                else toast("Pairing failed: "+error);
            })))
            .setNeutralButton("Use existing key",(dialog,which)->{
                settingsScreen=true;render();deviceInput.setText(address);
                ((View)deviceInput.getParent()).setVisibility(View.VISIBLE);
            }).setNegativeButton("Cancel",null).show();
    }
    private void scan(){if(!hasPermissions()){withPermission(this::scan);return;}stopScan();BluetoothAdapter adapter=getSystemService(BluetoothManager.class).getAdapter();if(adapter==null||!adapter.isEnabled()){toast("Enable Bluetooth first");return;}ArrayList<String> labels=new ArrayList<>(),addresses=new ArrayList<>();ArrayAdapter<String> list=new ArrayAdapter<>(this,android.R.layout.simple_list_item_1,labels);AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Nearby Pocket recorders").setAdapter(list,(d,which)->{String address=addresses.get(which);stopScan();chooseRecorder(address);}).setNegativeButton("Cancel",(d,w)->stopScan()).setOnCancelListener(d->stopScan()).create();scanning=new ScanCallback(){@Override public void onScanResult(int t,ScanResult result){String name=result.getDevice().getName();String address=result.getDevice().getAddress();if(name!=null&&(name.startsWith("PKT")||name.toLowerCase(Locale.US).contains("pocket"))&&!addresses.contains(address)){addresses.add(address);labels.add(name);runOnUiThread(list::notifyDataSetChanged);}}@Override public void onScanFailed(int error){toast("Bluetooth scan failed; retry");}};adapter.getBluetoothLeScanner().startScan(scanning);dialog.show();scanTimeout=()->{stopScan();if(labels.isEmpty()){dialog.dismiss();toast("No Pocket found. Keep it nearby and awake, then retry.");}};handler.postDelayed(scanTimeout,15000);}
    private void stopScan(){if(scanTimeout!=null){handler.removeCallbacks(scanTimeout);scanTimeout=null;}if(scanning!=null){try{BluetoothAdapter a=getSystemService(BluetoothManager.class).getAdapter();if(a!=null&&a.isEnabled())a.getBluetoothLeScanner().stopScan(scanning);}catch(SecurityException ignored){}scanning=null;}}
    void toast(String message){runOnUiThread(()->Toast.makeText(this,message,Toast.LENGTH_LONG).show());}
}
