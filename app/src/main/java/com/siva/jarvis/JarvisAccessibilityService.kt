package com.siva.jarvis
import android.accessibilityservice.AccessibilityService
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
class JarvisAccessibilityService:AccessibilityService(){
 companion object{var instance:JarvisAccessibilityService?=null}
 override fun onServiceConnected(){instance=this}
 override fun onAccessibilityEvent(e:AccessibilityEvent?){}
 override fun onInterrupt(){}
 override fun onDestroy(){instance=null;super.onDestroy()}
 fun home()=performGlobalAction(GLOBAL_ACTION_HOME)
 fun back()=performGlobalAction(GLOBAL_ACTION_BACK)
 fun recents()=performGlobalAction(GLOBAL_ACTION_RECENTS)
 fun clickText(text:String):Boolean{val root=rootInActiveWindow?:return false;val nodes=root.findAccessibilityNodeInfosByText(text);for(n in nodes){var cur:AccessibilityNodeInfo?=n;while(cur!=null){if(cur.isClickable){return cur.performAction(AccessibilityNodeInfo.ACTION_CLICK)};cur=cur.parent}};return false}
 fun screenText():String{val sb=StringBuilder();fun walk(n:AccessibilityNodeInfo?){if(n==null)return;n.text?.let{sb.append(it).append("\n")};for(i in 0 until n.childCount)walk(n.getChild(i))};walk(rootInActiveWindow);return sb.toString().take(3000)}
}
