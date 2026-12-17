package hk.danie.bpmed.reminder

object ReminderIntents {
    const val ACTION_DOSE = "hk.danie.bpmed.action.DOSE"
    const val ACTION_REPEAT = "hk.danie.bpmed.action.REPEAT"
    const val ACTION_SNOOZE_ALARM = "hk.danie.bpmed.action.SNOOZE_ALARM"
    const val ACTION_TAKEN = "hk.danie.bpmed.action.TAKEN"
    const val ACTION_SNOOZE = "hk.danie.bpmed.action.SNOOZE"

    const val EXTRA_MED_ID = "med_id"
    const val EXTRA_TIME = "time"
    const val EXTRA_SCHEDULED_AT = "scheduled_at"

    const val ACTION_STATE_CHANGED = "hk.danie.bpmed.action.STATE_CHANGED"
    const val EXTRA_DOSE_KEY = "dose_key"
}
