package island.singh.edgepanel;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

public class MedActionReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String medId = intent.getStringExtra("medId");
        int minute = intent.getIntExtra("minute", -1);
        String day = intent.getStringExtra("day");
        switch (intent.getAction()) {
            case MedNotify.ACTION_TAKEN:
                if (medId != null) MedNotify.taken(context, medId, minute, day);
                break;
            case MedNotify.ACTION_SKIP:
                if (medId != null) MedNotify.skip(context, medId, minute, day);
                break;
            case MedNotify.ACTION_SNOOZE:
                if (medId != null) MedNotify.snooze(context, medId, minute, day);
                break;
            case MedNotify.ACTION_ALARM:
                if (medId != null) {
                    MedNotify.onAlarm(context, medId, minute, day, intent.getBooleanExtra("snooze", false));
                }
                break;
            default:
                break;
        }
    }
}
