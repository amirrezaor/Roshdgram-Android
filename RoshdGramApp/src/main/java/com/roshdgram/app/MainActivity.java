package com.roshdgram.app;

import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;
import android.content.SharedPreferences;

public class MainActivity extends Activity {
    private static final String BASE = "https://oebghdluwthxfbrjfqgh.supabase.co";
    private static final String ANON = "eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im9lYmdoZGx1d3RoeGZicmpmcWdoIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTUzNjk5MDAsImV4cCI6MjExMDk0NTkwMH0.0fzehwm7nlkYaNcbXpnHWW86ZFfAn9FCBznzIHcR9b0";
    private static final int BG = Color.rgb(23,33,43), PANEL = Color.rgb(36,47,61), TEXT = Color.WHITE, MUTED = Color.rgb(160,174,190), BLUE = Color.rgb(42,123,185);
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler();
    private SharedPreferences prefs;
    private LinearLayout root, body, toolbar;
    private String accessToken="", refreshToken="", myId="", myName="";
    private JSONObject selectedUser;
    private EditText codeInput, usernameInput, nameInput, messageInput;
    private Runnable poller;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs = getSharedPreferences("roshdgram_session", MODE_PRIVATE);
        accessToken = prefs.getString("access",""); refreshToken = prefs.getString("refresh","");
        myId = prefs.getString("uid",""); myName = prefs.getString("username","");
        if (!accessToken.isEmpty() && !myId.isEmpty()) showUsers(); else showLogin();
    }

    private void baseScreen(String title) {
        if (poller != null) handler.removeCallbacks(poller);
        root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setBackgroundColor(BG);
        toolbar = new LinearLayout(this); toolbar.setGravity(Gravity.CENTER_VERTICAL); toolbar.setPadding(dp(18),dp(12),dp(18),dp(12)); toolbar.setBackgroundColor(BG);
        TextView heading = new TextView(this); heading.setText(title); heading.setTextColor(TEXT); heading.setTextSize(20); heading.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        toolbar.addView(heading,new LinearLayout.LayoutParams(0,dp(42),1));
        root.addView(toolbar,new LinearLayout.LayoutParams(-1,dp(60)));
        body = new LinearLayout(this); body.setOrientation(LinearLayout.VERTICAL); body.setPadding(dp(18),dp(10),dp(18),dp(12));
        root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        setContentView(root);
    }

    private void showLogin() {
        baseScreen("RoshdGram");
        TextView intro = label("ورود با کد اختصاصی",22,TEXT,true); intro.setGravity(Gravity.CENTER);
        body.addView(intro,new LinearLayout.LayoutParams(-1,dp(72)));
        TextView hint = label("بدون شماره تلفن و بدون ایمیل",14,MUTED,false); hint.setGravity(Gravity.CENTER);
        body.addView(hint);
        codeInput = field("کد ورود");
        usernameInput = field("نام کاربری (انگلیسی)");
        nameInput = field("نام نمایشی");
        body.addView(codeInput); body.addView(space(12)); body.addView(usernameInput); body.addView(space(12)); body.addView(nameInput); body.addView(space(20));
        Button enter = button("ورود / ساخت حساب");
        body.addView(enter,new LinearLayout.LayoutParams(-1,dp(50)));
        enter.setOnClickListener(v -> redeem());
        TextView note=label("کد هر کاربر فقط یک‌بار برای ثبت‌نام استفاده می‌شود. پس از ورود، نشست روی همین دستگاه ذخیره می‌شود.",12,MUTED,false);
        note.setGravity(Gravity.CENTER); body.addView(space(16)); body.addView(note);
    }

    private void redeem() {
        final String code=codeInput.getText().toString().trim();
        final String username=usernameInput.getText().toString().trim().toLowerCase();
        final String display=nameInput.getText().toString().trim();
        if (!(code.length()==60 || code.length()==70) || username.length()<3 || display.isEmpty()) { toast("کد، نام کاربری و نام نمایشی را کامل وارد کن."); return; }
        if (code.length()==70 && !username.equals("amirreza")) { toast("نام کاربری کد مالک باید amirreza باشد."); return; }
        if (code.length()==60 && username.equals("amirreza")) { toast("این نام کاربری رزرو مالک است."); return; }
        setBusy(true);
        io.execute(() -> {
            try {
                JSONObject auth = post("/auth/v1/signup", new JSONObject().put("data",new JSONObject()), "", false);
                String token=auth.optString("access_token"), refresh=auth.optString("refresh_token");
                if(token.isEmpty()) throw new Exception("ورود ناشناس از تنظیمات احراز هویت فعال نیست.");
                JSONObject body = new JSONObject().put("code",code).put("username",username).put("display_name",display);
                JSONObject profile = post("/functions/v1/redeem-access-code",body,token,true);
                String uid=profile.optString("id");
                if(uid.isEmpty()) throw new Exception("ساخت حساب ناموفق بود.");
                prefs.edit().putString("access",token).putString("refresh",refresh).putString("uid",uid).putString("username",username).apply();
                accessToken=token; refreshToken=refresh; myId=uid; myName=username;
                runOnUiThread(() -> showUsers());
            } catch(Exception e) { runOnUiThread(() -> { setBusy(false); toast(message(e)); }); }
        });
    }

    private void showUsers() {
        baseScreen("RoshdGram");
        TextView subtitle=label("گفت‌وگوها",14,MUTED,false); body.addView(subtitle);
        TextView status=label("حساب: @"+myName,13,MUTED,false); body.addView(status);
        Button refresh=button("به‌روزرسانی فهرست"); body.addView(refresh); refresh.setOnClickListener(v -> loadUsers());
        ScrollView scroll=new ScrollView(this); LinearLayout list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        loadUsersInto(list);
        Button logout=button("خروج از این دستگاه"); body.addView(logout); logout.setOnClickListener(v -> { prefs.edit().clear().apply(); accessToken=""; refreshToken=""; myId=""; myName=""; showLogin(); });
    }

    private void loadUsers() { showUsers(); }

    private void loadUsersInto(LinearLayout list) {
        io.execute(() -> {
            try {
                JSONArray users = getArray("/rest/v1/profiles?select=id,username,display_name,is_verified,is_premium&order=username.asc");
                runOnUiThread(() -> {
                    list.removeAllViews();
                    for(int i=0;i<users.length();i++) {
                        JSONObject u=users.optJSONObject(i); if(u==null || myId.equals(u.optString("id"))) continue;
                        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(12),dp(12),dp(12),dp(12)); row.setBackgroundColor(PANEL);
                        TextView avatar=label("●",26,BLUE,true); row.addView(avatar,new LinearLayout.LayoutParams(dp(42),dp(42)));
                        LinearLayout names=new LinearLayout(this); names.setOrientation(LinearLayout.VERTICAL);
                        names.addView(label(u.optString("display_name","کاربر"),16,TEXT,true));
                        names.addView(label("@"+u.optString("username"),12,MUTED,false));
                        row.addView(names,new LinearLayout.LayoutParams(0,-2,1));
                        list.addView(row,new LinearLayout.LayoutParams(-1,dp(68)));
                        View gap=space(6); list.addView(gap);
                        row.setOnClickListener(v -> openChat(u));
                    }
                    if(list.getChildCount()==0) list.addView(label("هنوز کاربر دیگری ثبت‌نام نکرده است.",14,MUTED,false));
                });
            } catch(Exception e) { runOnUiThread(() -> toast(message(e))); }
        });
    }

    private void openChat(JSONObject user) {
        selectedUser=user;
        String title=user.optString("display_name",user.optString("username"));
        baseScreen(title);
        TextView handle=label("@"+user.optString("username"),12,MUTED,false); toolbar.addView(handle);
        ScrollView scroll=new ScrollView(this); LinearLayout messages=new LinearLayout(this); messages.setOrientation(LinearLayout.VERTICAL); messages.setPadding(dp(4),dp(8),dp(4),dp(8)); scroll.addView(messages);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout composer=new LinearLayout(this); composer.setGravity(Gravity.CENTER_VERTICAL);
        messageInput=new EditText(this); messageInput.setSingleLine(false); messageInput.setMinLines(1); messageInput.setMaxLines(4); messageInput.setHint("پیام..."); messageInput.setTextColor(TEXT); messageInput.setHintTextColor(MUTED); messageInput.setBackgroundColor(PANEL); messageInput.setPadding(dp(12),dp(8),dp(12),dp(8));
        composer.addView(messageInput,new LinearLayout.LayoutParams(0,-2,1));
        Button send=button("ارسال"); composer.addView(send,new LinearLayout.LayoutParams(dp(76),dp(48)));
        body.addView(composer);
        send.setOnClickListener(v -> sendMessage());
        poller= new Runnable(){ public void run(){ loadMessages(messages,scroll); handler.postDelayed(this,3500); }};
        loadMessages(messages,scroll); handler.postDelayed(poller,3500);
    }

    private void loadMessages(LinearLayout view, ScrollView scroll) {
        JSONObject other=selectedUser; if(other==null) return;
        io.execute(() -> {
            try {
                String peer=other.getString("id");
                String filter="(and(sender_id.eq."+myId+",recipient_id.eq."+peer+"),and(sender_id.eq."+peer+",recipient_id.eq."+myId+"))";
                String path="/rest/v1/messages?select=id,sender_id,content,created_at&or="+URLEncoder.encode(filter,"UTF-8")+"&order=created_at.asc&limit=100";
                JSONArray rows=getArray(path);
                runOnUiThread(() -> {
                    view.removeAllViews();
                    for(int i=0;i<rows.length();i++) {
                        JSONObject m=rows.optJSONObject(i); if(m==null) continue;
                        boolean mine=myId.equals(m.optString("sender_id"));
                        TextView bubble=label(m.optString("content"),15,TEXT,false);
                        bubble.setPadding(dp(12),dp(9),dp(12),dp(9)); bubble.setBackgroundColor(mine?Color.rgb(42,82,120):PANEL);
                        LinearLayout line=new LinearLayout(this); line.setGravity(mine?Gravity.RIGHT:Gravity.LEFT);
                        line.addView(bubble,new LinearLayout.LayoutParams(-2,-2));
                        view.addView(line,new LinearLayout.LayoutParams(-1,-2)); view.addView(space(7));
                    }
                    scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
                });
            } catch(Exception e) { runOnUiThread(() -> toast(message(e))); }
        });
    }

    private void sendMessage() {
        String content=messageInput.getText().toString().trim(); if(content.isEmpty() || selectedUser==null) return;
        messageInput.setText("");
        io.execute(() -> {
            try {
                JSONObject row=new JSONObject().put("sender_id",myId).put("recipient_id",selectedUser.getString("id")).put("content",content).put("message_type","text");
                post("/rest/v1/messages",row,accessToken,true);
            } catch(Exception e) { runOnUiThread(() -> toast(message(e))); }
        });
    }

    private JSONObject post(String path, JSONObject data, String token, boolean useToken) throws Exception {
        return request(path,"POST",data.toString(),token,useToken);
    }
    private JSONObject request(String path,String method,String payload,String token,boolean useToken) throws Exception {
        URL url=new URL(BASE+path); HttpURLConnection c=(HttpURLConnection)url.openConnection(); c.setRequestMethod(method); c.setConnectTimeout(15000); c.setReadTimeout(15000);
        c.setRequestProperty("apikey",ANON); c.setRequestProperty("Content-Type","application/json"); c.setRequestProperty("Accept","application/json");
        c.setRequestProperty("Authorization","Bearer "+(useToken?token:ANON));
        if(payload!=null){ c.setDoOutput(true); try(OutputStream o=c.getOutputStream()){o.write(payload.getBytes(StandardCharsets.UTF_8));}}
        int status=c.getResponseCode(); InputStream in=status>=200&&status<300?c.getInputStream():c.getErrorStream();
        String text=read(in); c.disconnect();
        if(status==401 && useToken && !path.contains("/auth/v1/token")) {
            refreshSession();
            return request(path,method,payload,accessToken,true);
        }
        if(status<200||status>=300) throw new Exception(parseError(text,status));
        return text.isEmpty()?new JSONObject():new JSONObject(text);
    }
    private JSONArray getArray(String path) throws Exception {
        URL url=new URL(BASE+path); HttpURLConnection c=(HttpURLConnection)url.openConnection(); c.setRequestMethod("GET"); c.setConnectTimeout(15000); c.setReadTimeout(15000);
        c.setRequestProperty("apikey",ANON); c.setRequestProperty("Authorization","Bearer "+accessToken); c.setRequestProperty("Accept","application/json");
        int status=c.getResponseCode(); String text=read(status>=200&&status<300?c.getInputStream():c.getErrorStream()); c.disconnect();
        if(status==401) { refreshSession(); return getArray(path); }
        if(status<200||status>=300) throw new Exception(parseError(text,status)); return new JSONArray(text);
    }
    private void refreshSession() throws Exception {
        if(refreshToken.isEmpty()) throw new Exception("نشست منقضی شده؛ باید دوباره با کد ورود ثبت‌نام کنی.");
        JSONObject refreshed=request("/auth/v1/token?grant_type=refresh_token","POST",
            new JSONObject().put("refresh_token",refreshToken).toString(),"",false);
        accessToken=refreshed.optString("access_token");
        refreshToken=refreshed.optString("refresh_token",refreshToken);
        if(accessToken.isEmpty()) throw new Exception("تمدید نشست ناموفق بود.");
        prefs.edit().putString("access",accessToken).putString("refresh",refreshToken).apply();
    }
    private String read(InputStream in) throws Exception { if(in==null)return ""; ByteArrayOutputStream b=new ByteArrayOutputStream(); byte[] buf=new byte[4096]; int n; while((n=in.read(buf))>0)b.write(buf,0,n); return b.toString("UTF-8"); }
    private String parseError(String s,int code) { try { JSONObject j=new JSONObject(s); return j.optString("message",j.optString("error_description",j.optString("error","HTTP "+code))); } catch(Exception e){return "خطای ارتباط با سرور ("+code+")";} }
    private String message(Exception e){return e.getMessage()==null?"خطای نامشخص":e.getMessage();}
    private void setBusy(boolean b){ if(codeInput!=null)codeInput.setEnabled(!b); }
    private EditText field(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setPadding(dp(14),0,dp(14),0);e.setBackgroundColor(PANEL);return e;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextColor(TEXT);b.setAllCaps(false);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BLUE));return b;}
    private View space(int h){View v=new View(this);v.setLayoutParams(new LinearLayout.LayoutParams(1,dp(h)));return v;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){super.onDestroy();if(poller!=null)handler.removeCallbacks(poller);io.shutdownNow();}
}
