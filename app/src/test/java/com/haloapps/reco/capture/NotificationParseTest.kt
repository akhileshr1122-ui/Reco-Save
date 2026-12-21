package com.haloapps.reco.capture

import android.app.Application
import android.app.Notification
import android.app.Person
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Checks which chat notifications Reco saves, and under which chat. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [34])
class NotificationParseTest {
    private val ctx: Context = ApplicationProvider.getApplicationContext()

    private fun plain(channel: String, title: String?, text: String?, category: String? = null): Notification =
        Notification.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .apply { if (title != null) setContentTitle(title) }
            .apply { if (text != null) setContentText(text) }
            .apply { if (category != null) setCategory(category) }
            .build()

    private fun messaging(channel: String, title: String?, conversation: String?, vararg msgs: Pair<String?, String>): Notification {
        val me = Person.Builder().setName("Me").build()
        val style = Notification.MessagingStyle(me)
        if (conversation != null) style.setConversationTitle(conversation)
        msgs.forEachIndexed { i, (who, text) ->
            style.addMessage(text, 1_700_000_000_000L + i * 1000, who?.let { Person.Builder().setName(it).build() })
        }
        return Notification.Builder(ctx, channel)
            .setSmallIcon(android.R.drawable.sym_def_app_icon)
            .apply { if (title != null) setContentTitle(title) }
            .setStyle(style)
            .build()
    }

    @Test
    fun instagramMessagingStyleTitledInstagramIsSaved() {
        // This shape used to be dropped because the title was the app's own name.
        val n = messaging("ig_direct", "Instagram", null, "samsonraju" to "are you coming tonight?")
        val out = WhatsAppNotificationListener.parse("Instagram", "com.instagram.android", n, "ig_direct")
        assertEquals(1, out.size)
        assertEquals("samsonraju", out[0].chat)
        assertEquals("are you coming tonight?", out[0].text)
        assertTrue(out[0].exactTs)
    }

    @Test
    fun instagramPlainDirectWithSenderInTextIsSavedUnderSender() {
        val n = plain("ig_direct", "akhilesh_reddie", "samsonraju: are you coming tonight?")
        val out = WhatsAppNotificationListener.parse("Instagram", "com.instagram.android", n, "ig_direct")
        assertEquals(1, out.size)
        assertEquals("samsonraju", out[0].chat)
        assertEquals("samsonraju", out[0].sender)
        assertEquals("are you coming tonight?", out[0].text)
    }

    @Test
    fun instagramPlainDirectTitledWithSenderIsSaved() {
        val n = plain("ig_direct_messages", "samsonraju", "are you coming tonight?")
        val out = WhatsAppNotificationListener.parse("Instagram", "com.instagram.android", n, "ig_direct_messages")
        assertEquals(1, out.size)
        assertEquals("samsonraju", out[0].chat)
    }

    @Test
    fun instagramLikesAreNotChats() {
        val n = plain("ig_likes", "Instagram", "samsonraju liked your photo.")
        assertTrue(WhatsAppNotificationListener.parse("Instagram", "com.instagram.android", n, "ig_likes").isEmpty())
        val n2 = plain("ig_comments", "akhilesh_reddie", "samsonraju commented: nice")
        assertTrue(WhatsAppNotificationListener.parse("Instagram", "com.instagram.android", n2, "ig_comments").isEmpty())
    }

    @Test
    fun instagramPlainMarkedAsMessageIsSaved() {
        val n = plain("some_channel", "samsonraju", "hello", Notification.CATEGORY_MESSAGE)
        assertEquals(1, WhatsAppNotificationListener.parse("Instagram", "com.instagram.android", n, "some_channel").size)
    }

    @Test
    fun messengerPlainWithoutCategoryIsSaved() {
        val n = plain("messenger_orca_050_messaging", "Vida Mariezen", "Is it still available?")
        val out = WhatsAppNotificationListener.parse("Messenger", "com.facebook.orca", n, "messenger_orca_050_messaging")
        assertEquals(1, out.size)
        assertEquals("Vida Mariezen", out[0].chat)
        assertEquals("Is it still available?", out[0].text)
    }

    @Test
    fun messengerMessagingStyleGroupIsSaved() {
        val n = messaging("messaging", "Family", "Family", "Asha" to "dinner at 8", null to "ok")
        val out = WhatsAppNotificationListener.parse("Messenger", "com.facebook.orca", n, "messaging")
        assertEquals(1, out.size) // your own "ok" is not saved
        assertEquals("Family", out[0].chat)
        assertEquals("Asha", out[0].sender)
        assertTrue(out[0].isGroup)
    }

    @Test
    fun facebookAppChatsAreSavedButNotOtherFacebookNotifications() {
        val chat = plain("facebook_messaging", "Gaurav", "I can do 400 cash tomorrow")
        assertEquals(1, WhatsAppNotificationListener.parse("Facebook", "com.facebook.katana", chat, "facebook_messaging").size)
        val like = plain("facebook_notifications", "Facebook", "Gaurav liked your post.")
        assertTrue(WhatsAppNotificationListener.parse("Facebook", "com.facebook.katana", like, "facebook_notifications").isEmpty())
    }

    @Test
    fun teamsPlainIsSaved() {
        val n = plain("chats", "Priya Nair", "Can you send the report?")
        val out = WhatsAppNotificationListener.parse("Teams", "com.microsoft.teams", n, "chats")
        assertEquals(1, out.size)
        assertEquals("Priya Nair", out[0].chat)
    }

    @Suppress("DEPRECATION")
    @Test
    fun messagingStyleWithPlainSenderNameIsSaved() {
        // The older addMessage(text, time, "name") form, as "adb shell cmd notification post -S messaging" uses.
        val style = Notification.MessagingStyle("You").setConversationTitle("Test chat")
        style.addMessage("Saved from a notification", 1_700_000_000_000L, "Asha")
        val n = Notification.Builder(ctx, "shell_cmd").setSmallIcon(android.R.drawable.sym_def_app_icon)
            .setContentText("Saved from a notification").setStyle(style).build()
        val out = WhatsAppNotificationListener.parse("Shell", "com.android.shell", n, "shell_cmd")
        assertEquals(1, out.size)
        assertEquals("Asha", out[0].sender)
    }

    @Test
    fun whatsAppStillWorks() {
        val n = messaging("individual_chat", "Ashritha", null, "Ashritha" to "call me")
        val out = WhatsAppNotificationListener.parse("WhatsApp", "com.whatsapp", n, "individual_chat")
        assertEquals(1, out.size)
        assertEquals("Ashritha", out[0].chat)
        val summary = plain("group_chat_defaults", "WhatsApp", "3 new messages")
        assertTrue(WhatsAppNotificationListener.parse("WhatsApp", "com.whatsapp", summary, "x").isEmpty())
    }

    @Test
    fun otherAppsNeedTheMessageCategory() {
        val promo = plain("promos", "Big sale", "50% off today")
        assertTrue(WhatsAppNotificationListener.parse("Shop", "com.example.shop", promo, "promos").isEmpty())
        val msg = plain("chat", "Sam", "hi", Notification.CATEGORY_MESSAGE)
        assertEquals(1, WhatsAppNotificationListener.parse("Chat", "com.example.chat", msg, "chat").size)
    }

    @Test
    fun notificationLogDescribesTheNotification() {
        val n = plain("ig_direct", "akhilesh_reddie", "samsonraju: hi")
        val d = NotificationLog.describe(n, 1, null)
        assertTrue(d, d.contains("channel=ig_direct"))
        assertTrue(d, d.contains("android.title=akhilesh_reddie"))
        assertTrue(d, d.contains("android.text=samsonraju: hi"))
    }
}
