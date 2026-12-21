package com.siva.jarvis
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
class NotifService:NotificationListenerService(){
 companion object{val recent=mutableListOf<String>()}
 override fun onNotificationPosted(sbn:StatusBarNotification?){
  val e=sbn?.notification?.extras?:return
  val t=e.getString("android.title")?:""; val x=e.getCharSequence("android.text")?.toString()?:""
  if(t.isNotBlank()){recent.add(0,"$t: $x");while(recent.size>10)recent.removeAt(recent.lastIndex)}
 }
}
