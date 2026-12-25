package mattecarra.accapp.dialogs

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.BaseAdapter
import android.widget.SpinnerAdapter
import android.widget.TextView
import androidx.lifecycle.LiveData
import androidx.lifecycle.Observer
import com.afollestad.materialdialogs.MaterialDialog
import com.afollestad.materialdialogs.callbacks.onDismiss
import com.afollestad.materialdialogs.customview.customView
import mattecarra.accapp.R
import mattecarra.accapp.databinding.ScheduleDialogBinding
import mattecarra.accapp.models.AccaProfile
import mattecarra.accapp.models.Schedule
import java.util.Locale

/** Entry of the profile picker; negative ids are actions rather than stored profiles. */
private class ProfileChoice(val id: Long, val name: String)

private class ProfileSpinnerAdapter : BaseAdapter(), SpinnerAdapter
{
    private var mList = emptyList<ProfileChoice>()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View
    {
        val view =  convertView ?: LayoutInflater.from(parent.context).inflate(android.R.layout.simple_spinner_dropdown_item, parent, false)
        view.findViewById<TextView>(android.R.id.text1).text = getItem(position).name
        return view
    }

    fun setItems(list: List<ProfileChoice>) {
        mList = list
        notifyDataSetChanged()
    }

    override fun getItem(position: Int): ProfileChoice = mList[position]

    override fun getItemId(position: Int): Long = mList[position].id

    override fun getCount(): Int = mList.size
}

private const val TYPE_ONCE = 1
private const val TYPE_BOOT = 2

typealias AddScheduleListener = ((profileId: Long, scheduleName: String, time: String,
                                  executeOnce: Boolean, executeOnBoot: Boolean) -> Unit)

fun MaterialDialog.addScheduleDialog(
    profilesLiveData: LiveData<List<AccaProfile>>,
    listener: AddScheduleListener
): MaterialDialog = scheduleDialog(profilesLiveData,
    listOf(ProfileChoice(-1, context.getString(R.string.new_config))), null, listener)

private fun MaterialDialog.scheduleDialog(
    profilesLiveData: LiveData<List<AccaProfile>>,
    actions: List<ProfileChoice>,
    schedule: Schedule?,
    listener: AddScheduleListener
): MaterialDialog
{
    val adapter = ProfileSpinnerAdapter()
    val observer = Observer<List<AccaProfile>> { profiles ->
        adapter.setItems(actions + profiles.map { ProfileChoice(it.uid.toLong(), it.profileName) })
    }

    val binding = ScheduleDialogBinding.inflate(layoutInflater)
    customView(view = binding.root)

    val spinner = binding.profileSelector
    val timePicker = binding.timePicker
    val timePickerContainer = binding.timePickerContainer
    val scheduleTypeSpinner = binding.scheduleTypeSelector
    val scheduleName = binding.scheduleNameEditText
    val executeOnBootCheckBox = binding.executeOnBootCheckbox

    positiveButton(R.string.save) { dialog ->

            val scheduleType = scheduleTypeSpinner.selectedItemPosition
            val time = if (scheduleType == TYPE_BOOT) "boot" else
                String.format(Locale.ROOT, "%02d%02d", timePicker.hour, timePicker.minute)

            listener(spinner.selectedItemId, scheduleName.text.toString(), time, scheduleType == TYPE_ONCE,
                executeOnBootCheckBox.isChecked && scheduleType != TYPE_BOOT)
        }
        .onDismiss { profilesLiveData.removeObserver(observer) }

    profilesLiveData.observeForever(observer)
    spinner.adapter = adapter

    scheduleTypeSpinner.onItemSelectedListener = object: AdapterView.OnItemSelectedListener
    {
        override fun onNothingSelected(parent: AdapterView<*>?) {}
        override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long)
        {
            timePickerContainer.visibility = if (position == TYPE_BOOT) View.GONE else View.VISIBLE
        }
    }

    timePicker.setIs24HourView(true)

    schedule?.let { schedule ->
        scheduleTypeSpinner.setSelection(
            when {
                schedule.isBootSchedule() -> TYPE_BOOT
                schedule.executeOnce -> TYPE_ONCE
                else -> 0
            }
        )

        schedule.getTime()?.let { (hour, minute) -> timePicker.hour = hour ; timePicker.minute = minute }
        scheduleName.setText(schedule.profile.scheduleName)
        executeOnBootCheckBox.isChecked = schedule.executeOnBoot
    }

    return this
}

typealias EditScheduleListener =
        ((profileId: Long, profileName: String, time: String, executeOnce: Boolean, executeOnBoot: Boolean) -> Unit)


fun MaterialDialog.editScheduleDialog(
    schedule: Schedule,
    profilesLiveData: LiveData<List<AccaProfile>>,
    listener: EditScheduleListener
): MaterialDialog = scheduleDialog(profilesLiveData, listOf(
    ProfileChoice(-1, context.getString(R.string.schedule_profile_keep_current)),
    ProfileChoice(-2, context.getString(R.string.schedule_profile_edit_current)),
    ProfileChoice(-3, context.getString(R.string.new_config))
), schedule, listener)
