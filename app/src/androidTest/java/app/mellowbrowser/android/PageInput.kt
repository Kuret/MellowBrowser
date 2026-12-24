package app.mellowbrowser.android

import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.action.ViewActions.click
import androidx.test.espresso.matcher.ViewMatchers.isAssignableFrom
import androidx.test.espresso.matcher.ViewMatchers.isDisplayed
import org.hamcrest.Matchers.allOf

/** Deliver a real touch to the visible Gecko surface after Android has settled the window change. */
internal fun tapWebPage() {
    onView(allOf(isAssignableFrom(PageView::class.java), isDisplayed())).perform(click())
}
