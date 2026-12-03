package io.github.nath_goa.usugami

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import io.github.nath_goa.usugami.data.RatePrompts

/**
 * Runs the device tests with Usugami's request to be rated turned off. The tests of an edition
 * share one process, and Usugami asks once each time it runs, over the first result saved or
 * shared: left on, the question would cover the result screen of whichever test got there first.
 * RatePromptDeviceTest turns it on for itself.
 */
class UsugamiTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle?) {
        RatePrompts.enabled = false
        super.onCreate(arguments)
    }
}
