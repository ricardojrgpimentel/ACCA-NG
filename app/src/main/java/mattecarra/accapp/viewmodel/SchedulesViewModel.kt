package mattecarra.accapp.viewmodel

import android.app.Application
import android.widget.Toast
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.viewModelScope
import androidx.preference.PreferenceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import mattecarra.accapp.R
import mattecarra.accapp.acc.Acc
import mattecarra.accapp.acc.ConfigUpdaterEnable
import mattecarra.accapp.database.AccaRoomDatabase
import mattecarra.accapp.database.ScheduleDao
import mattecarra.accapp.djs.Djs
import mattecarra.accapp.djs.ScheduleFile
import mattecarra.accapp.models.AccConfig
import mattecarra.accapp.models.ScheduleProfile
import mattecarra.accapp.models.Schedule
import mattecarra.accapp.utils.LogExt

class SchedulesViewModel(application: Application) : AndroidViewModel(application) {
    val schedules = MutableLiveData<List<Schedule>>()

    private val mSchedulesDao: ScheduleDao
    private val mSharedPrefs = PreferenceManager.getDefaultSharedPreferences(application)
    // One change at a time: each one rewrites the DJS file and rereads the list.
    private val mutex = Mutex()

    init {
        mSchedulesDao = AccaRoomDatabase.getDatabase(application).scheduleDao()
        refresh()
    }

    fun refresh() = change { true }

    private fun change(operation: suspend () -> Boolean) = viewModelScope.launch {
        mutex.withLock {
            val successful = try {
                withContext(Dispatchers.IO) { operation() }
            } catch (ex: CancellationException) { throw ex
            } catch (ex: Exception) {
                LogExt().e("SchedulesViewModel", "Schedule change failed: $ex")
                false
            }
            if (!successful)
                Toast.makeText(getApplication(), R.string.error_occurred, Toast.LENGTH_LONG).show()
            try {
                schedules.value = withContext(Dispatchers.IO) { readSchedules() }
            } catch (ex: CancellationException) { throw ex
            } catch (ex: Exception) {
                LogExt().e("SchedulesViewModel", "Unable to read schedules: $ex")
            }
        }
    }

    private suspend fun readSchedules(): List<Schedule> = Djs.instance.list().mapNotNull { entry ->
        val scheduleProfile = getScheduleProfileById(entry.scheduleProfileId)
        if (scheduleProfile != null)
            Schedule(entry.isEnabled, entry.time, entry.executeOnce, entry.executeOnBoot, scheduleProfile).also {
                // Saved by a version whose boot schedules ran before ACC was ready.
                if (it.runsOnBoot() && ScheduleFile.WAIT_FOR_ACC !in entry.command) save(it)
            }
        else {
            Djs.instance.deleteById(entry.scheduleProfileId)
            null
        }
    }

    private suspend fun save(schedule: Schedule): Boolean =
        Djs.instance.save(schedule.toDjsSchedule(Acc.instance, ConfigUpdaterEnable(mSharedPrefs)))

    fun addSchedule(scheduleName: String, time: String, executeOnce: Boolean, executeOnBoot: Boolean, profile: AccConfig) = change {
        val id = mSchedulesDao.insert(ScheduleProfile(0, scheduleName, profile)).toInt()
        val saved = try {
            save(Schedule(true, time, executeOnce, executeOnBoot, ScheduleProfile(id, scheduleName, profile)))
        } catch (ex: Exception) {
            mSchedulesDao.deleteById(id)
            throw ex
        }
        if (!saved) mSchedulesDao.deleteById(id)
        saved
    }

    fun editSchedule(id: Int, scheduleName: String, isEnabled: Boolean, time: String, executeOnce: Boolean, executeOnBoot: Boolean, profile: AccConfig) = change {
        val scheduleProfile = ScheduleProfile(id, scheduleName, profile)
        val saved = save(Schedule(isEnabled, time, executeOnce, executeOnBoot, scheduleProfile))
        // The list shows the stored profile: keep it equal to what DJS will run.
        if (saved) mSchedulesDao.update(scheduleProfile)
        saved
    }

    fun removeSchedule(schedule: Schedule) = change {
        val deleted = Djs.instance.deleteById(schedule.profile.uid)
        if (deleted) mSchedulesDao.deleteById(schedule.profile.uid)
        deleted
    }

    suspend fun getScheduleProfileById(id: Int): ScheduleProfile? {
        return mSchedulesDao.getScheduleById(id)
    }
}
