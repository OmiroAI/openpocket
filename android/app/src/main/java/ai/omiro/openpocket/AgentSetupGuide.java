package ai.omiro.openpocket;

import android.app.AlertDialog;
import android.content.Intent;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.view.Gravity;
import android.widget.*;

final class AgentSetupGuide {
    private record Step(String title, String detail) {}
    private record Guide(String title, String url, Step... steps) {}

    private static Guide guide(String kind) {
        return switch (kind) {
            case "Grok Bot" -> new Guide("Connect Grok Bot", "https://docs.grok.com/grok-bot/skills-routines-and-automations",
                new Step("Ask your bot for a routine", "In your bot’s chat, ask it to create a webhook-triggered routine that reads the transcript, agent_instructions and recording_context from each request."),
                new Step("Find the URL and key on desktop", "Open the bot’s name → Details → Routines. Open the active routine and find Webhook."),
                new Step("Paste the two values here", "Copy POST to into Webhook endpoint. Copy key into API key. Choose Save."),
                new Step("Find the result", "Send a new transcript. Open the bot’s chat to read its response. Check Run history if the result hasn’t appeared."));
            case "Muse" -> new Guide("Use a transcript with Muse", null,
                new Step("For one recording, use chat", "In Library, open a finished recording. Press and hold the transcript, select the text and copy it. Paste it into your Muse chat with your request."),
                new Step("For automatic delivery, connect an inbox", "Use an HTTPS inbox or bridge that you control and Muse can read. Ask its owner for the POST address and any bearer key. A Muse chat link cannot receive these uploads."),
                new Step("Tell Muse what to read", "Connect Muse to that inbox and ask it to check for new recordings, read transcript, agent_instructions and recording_context, and remember each recording_id it has handled."),
                new Step("Connect Open Pocket", "Paste the inbox address and key in this form and save. A delivered recording has reached the inbox. Open Muse to check the resulting note."));
            case "Hermes" -> new Guide("Connect Hermes", "https://hermes-agent.nousresearch.com/docs/user-guide/messaging/webhooks",
                new Step("Create a signed webhook", "In your Hermes gateway, enable webhooks and add a route accepting recording.transcribed with a signing secret."),
                new Step("Choose how Hermes handles the note", "Have the route pass transcript, agent_instructions and recording_context to your agent. Choose where Hermes should deliver the result."),
                new Step("Connect this phone", "Paste the route’s full HTTPS address and signing secret, then save."));
            default -> new Guide("Connect a webhook", null,
                new Step("Prepare an inbox", "Use an HTTPS endpoint that accepts a JSON POST and returns a successful response after accepting it."),
                new Step("Connect this phone", "Enter its full URL and optional bearer key. Incoming requests include transcript and recording_id. Use that ID to recognize retries."));
        };
    }

    static void show(MainActivity activity, String kind) {
        Guide guide=guide(kind);
        LinearLayout body=new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(activity.dp(20),activity.dp(8),activity.dp(20),activity.dp(12));
        int number=0;
        for(Step step:guide.steps()) {
            LinearLayout row=new LinearLayout(activity);
            row.setPadding(0,activity.dp(8),0,activity.dp(8));
            body.addView(row);
            TextView index=new TextView(activity);
            index.setText(Integer.toString(++number));
            index.setGravity(Gravity.CENTER);
            index.setTextColor(activity.getColor(R.color.pocket_ink));
            GradientDrawable badge=new GradientDrawable();
            badge.setShape(GradientDrawable.OVAL);
            badge.setColor(activity.getColor(R.color.pocket_soft));
            index.setBackground(badge);
            row.addView(index,new LinearLayout.LayoutParams(activity.dp(32),activity.dp(32)));
            LinearLayout copy=new LinearLayout(activity);
            copy.setOrientation(LinearLayout.VERTICAL);
            copy.setPadding(activity.dp(12),0,0,0);
            row.addView(copy,new LinearLayout.LayoutParams(0,-2,1));
            TextView title=new TextView(activity);
            title.setText(step.title());
            title.setTextSize(16);
            title.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            copy.addView(title);
            TextView detail=new TextView(activity);
            detail.setText(step.detail());
            detail.setTextSize(15);
            detail.setTextIsSelectable(true);
            copy.addView(detail);
        }
        ScrollView scroll=new ScrollView(activity);
        scroll.addView(body);
        AlertDialog.Builder dialog=new AlertDialog.Builder(activity).setTitle(guide.title()).setView(scroll)
            .setPositiveButton("Back to setup",null);
        if(guide.url()!=null) dialog.setNeutralButton("Provider docs",(d,w)->{
            try {activity.startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(guide.url())));}
            catch(android.content.ActivityNotFoundException e){activity.toast("No browser is available");}
        });
        dialog.show();
    }
}
