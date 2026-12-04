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
    private static final int BG = Color.rgb(23,33,43), PANEL = Color.rgb(31,43,56), TEXT = Color.rgb(245,247,250), MUTED = Color.rgb(143,163,180), BLUE = Color.rgb(82,136,193), DIVIDER = Color.rgb(42,57,72);
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler();
    private SharedPreferences prefs;
    private LinearLayout root, body, toolbar;
    private String accessToken="", refreshToken="", myId="", myName="", myRole="user";
    private JSONObject selectedUser;
    private EditText codeInput, telegramInput, messageInput;
    private Runnable poller;

    @Override public void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);
        prefs = getSharedPreferences("roshdgram_session", MODE_PRIVATE);
        accessToken = prefs.getString("access",""); refreshToken = prefs.getString("refresh","");
        myId = prefs.getString("uid",""); myName = prefs.getString("username",""); myRole = prefs.getString("role","user");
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
        baseScreen("رشدگرام");
        body.setGravity(Gravity.CENTER_HORIZONTAL);
        View topSpace=space(34); body.addView(topSpace);
        TextView mark=label("ر",42,Color.WHITE,true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(round(BLUE,dp(26)));
        LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(dp(88),dp(88)); mp.gravity=Gravity.CENTER;
        body.addView(mark,mp);
        TextView title=label("رشدگرام",28,TEXT,true); title.setGravity(Gravity.CENTER);
        body.addView(title,new LinearLayout.LayoutParams(-1,dp(54)));
        TextView caption=label("پیام‌رسانی ساده، سریع و امن",14,MUTED,false); caption.setGravity(Gravity.CENTER);
        body.addView(caption,new LinearLayout.LayoutParams(-1,dp(34)));
        body.addView(space(38));
        TextView codeTitle=label("کد ورود",14,TEXT,true); body.addView(codeTitle);
        body.addView(space(8));
        codeInput=field("کد اختصاصی خود را وارد کنید");
        codeInput.setInputType(android.text.InputType.TYPE_CLASS_TEXT | android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD);
        body.addView(codeInput,new LinearLayout.LayoutParams(-1,dp(54)));
        body.addView(space(16));
        Button enter=button("ورود به رشدگرام");
        body.addView(enter,new LinearLayout.LayoutParams(-1,dp(52)));
        enter.setOnClickListener(v -> redeem());
        body.addView(space(24));
        TextView help=label("برای دریافت کد ورود، با مالک رشدگرام در تلگرام تماس بگیر:",13,MUTED,false);
        help.setGravity(Gravity.CENTER);
        body.addView(help,new LinearLayout.LayoutParams(-1,-2));
        TextView owner=label("@AMIRREZA777OR",15,Color.rgb(100,181,246),true);
        owner.setGravity(Gravity.CENTER);
        body.addView(owner,new LinearLayout.LayoutParams(-1,dp(42)));
        TextView foot=label("با ورود، حساب کاربری شما روی این دستگاه ذخیره می‌شود.",11,MUTED,false);
        foot.setGravity(Gravity.CENTER);
        body.addView(foot,new LinearLayout.LayoutParams(-1,dp(42)));
    }

    private void redeem() {
        final String code=codeInput.getText().toString().trim();
        if (!(code.length()==60 || code.length()==70)) {
            toast("کد ورود معتبر نیست.");
            return;
        }
        setBusy(true);
        io.execute(() -> {
            try {
                JSONObject auth = post("/auth/v1/signup", new JSONObject().put("data",new JSONObject()), "", false);
                String token=auth.optString("access_token"), refresh=auth.optString("refresh_token");
                if(token.isEmpty()) throw new Exception("ورود ناشناس از تنظیمات احراز هویت فعال نیست.");
                JSONObject body = new JSONObject().put("code",code);
                JSONObject profile = post("/functions/v1/redeem-access-code",body,token,true);
                String uid=profile.optString("id");
                String username=profile.optString("username");
                if(uid.isEmpty() || username.isEmpty()) throw new Exception("ساخت حساب ناموفق بود.");
                String role=profile.optString("role","user");
                prefs.edit().putString("access",token).putString("refresh",refresh).putString("uid",uid).putString("username",username).putString("role",role).apply();
                accessToken=token; refreshToken=refresh; myId=uid; myName=username; myRole=role;
                runOnUiThread(() -> showUsers());
            } catch(Exception e) { runOnUiThread(() -> { setBusy(false); toast(message(e)); }); }
        });
    }

    private void showUsers() {
        baseScreen("رشدگرام");
        body.setPadding(0,0,0,0);
        toolbar.removeAllViews();
        TextView brand=label("رشدگرام",21,TEXT,true); toolbar.addView(brand,new LinearLayout.LayoutParams(0,dp(46),1));
        TextView searchIcon=label("⌕",30,TEXT,false); toolbar.addView(searchIcon,new LinearLayout.LayoutParams(dp(42),dp(46)));
        TextView profile=label("●",24,Color.rgb(100,181,246),true); toolbar.addView(profile,new LinearLayout.LayoutParams(dp(36),dp(46)));
        LinearLayout header=new LinearLayout(this); header.setOrientation(LinearLayout.VERTICAL); header.setPadding(dp(18),dp(8),dp(18),0);
        TextView section=label("همهٔ گفتگوها",18,TEXT,true); header.addView(section);
        TextView account=label("حساب شما  •  @"+myName,12,MUTED,false); header.addView(account);
        body.addView(header,new LinearLayout.LayoutParams(-1,dp(54)));
        EditText search=field("جستجوی افراد و گفتگوها"); LinearLayout.LayoutParams searchLp=new LinearLayout.LayoutParams(-1,dp(46)); searchLp.setMargins(dp(14),dp(4),dp(14),0); body.addView(search,searchLp);
        searchIcon.setOnClickListener(v -> {search.requestFocus();((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).showSoftInput(search,android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);});
        body.addView(space(8));
        ScrollView scroll=new ScrollView(this); LinearLayout list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        loadUsersInto(list);
        LinearLayout nav=new LinearLayout(this); nav.setGravity(Gravity.CENTER); nav.setBackgroundColor(PANEL);
        String[] tabs={"گفتگوها","مخاطبین","تنظیمات"};
        for(String tab:tabs){TextView t=label(tab,12,tab.equals("گفتگوها")?Color.rgb(100,181,246):MUTED,true);t.setGravity(Gravity.CENTER);nav.addView(t,new LinearLayout.LayoutParams(0,dp(54),1));}
        body.addView(nav,new LinearLayout.LayoutParams(-1,dp(54)));
        if ("owner".equals(myRole)) {
            Button admin=button("پنل مدیریت مالک"); body.addView(admin); admin.setOnClickListener(v -> showOwnerPanel());
        }
        search.addTextChangedListener(new android.text.TextWatcher(){
            public void beforeTextChanged(CharSequence a,int st,int c,int af){}
            public void onTextChanged(CharSequence q,int st,int before,int count){
                for(int i=0;i<list.getChildCount();i++){View v=list.getChildAt(i); Object tag=v.getTag(); if(tag instanceof String) v.setVisibility(((String)tag).toLowerCase().contains(q.toString().toLowerCase())?View.VISIBLE:View.GONE);}
            }
            public void afterTextChanged(android.text.Editable e){}
        });
        profile.setOnClickListener(v -> new android.app.AlertDialog.Builder(this).setTitle("حساب کاربری")
            .setMessage("نام کاربری: @"+myName+"\nشناسه مالک: @AMIRREZA777OR")
            .setPositiveButton("خروج از حساب",(d,w)->{prefs.edit().clear().apply();accessToken="";refreshToken="";myId="";myName="";myRole="user";showLogin();})
            .setNegativeButton("بستن",null).show());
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
                        LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(16),dp(10),dp(16),dp(10)); row.setBackgroundColor(BG);
                        String display=u.optString("display_name","کاربر");
                        TextView avatar=label(display.isEmpty()?"ک":display.substring(0,1),20,Color.WHITE,true); avatar.setGravity(Gravity.CENTER); avatar.setBackground(round(BLUE,dp(28)));
                        row.addView(avatar,new LinearLayout.LayoutParams(dp(50),dp(50)));
                        LinearLayout names=new LinearLayout(this); names.setOrientation(LinearLayout.VERTICAL); names.setPadding(dp(12),0,0,0);
                        names.addView(label(display,16,TEXT,true));
                        names.addView(label("برای شروع گفتگو پیام بفرستید",13,MUTED,false));
                        row.addView(names,new LinearLayout.LayoutParams(0,-2,1));
                        TextView time=label("رشدگرام",10,MUTED,false); row.addView(time);
                        row.setTag((display+" "+u.optString("username","")).toLowerCase());
                        list.addView(row,new LinearLayout.LayoutParams(-1,dp(72)));
                        View gap= new View(this); gap.setBackgroundColor(DIVIDER); LinearLayout.LayoutParams dividerLp=new LinearLayout.LayoutParams(-1,dp(1)); dividerLp.setMargins(dp(78),0,0,0); list.addView(gap,dividerLp);
                        row.setOnClickListener(v -> openChat(u));
                    }
                    if(list.getChildCount()==0) list.addView(label("هنوز کاربر دیگری ثبت‌نام نکرده است.",14,MUTED,false));
                });
            } catch(Exception e) { runOnUiThread(() -> toast(message(e))); }
        });
    }


    private JSONObject ownerCall(JSONObject payload) throws Exception {
        return post("/functions/v1/owner-admin", payload, accessToken, true);
    }

    private void showOwnerPanel() {
        baseScreen("مدیریت مالک");
        TextView note=label("مدیریت کاربران، گزارش‌ها، گروه‌ها و کانال‌ها",14,MUTED,false);
        body.addView(note);
        Button users=button("مدیریت کاربران");
        Button reports=button("بررسی گزارش‌ها");
        Button groups=button("گروه‌ها و کانال‌ها");
        Button audit=button("گزارش فعالیت مدیر");
        body.addView(space(12)); body.addView(users); body.addView(space(8));
        body.addView(reports); body.addView(space(8)); body.addView(groups); body.addView(space(8)); body.addView(audit);
        Button back=button("بازگشت به گفتگوها"); body.addView(space(18)); body.addView(back);
        users.setOnClickListener(v -> loadAdminUsers());
        reports.setOnClickListener(v -> loadAdminReports());
        groups.setOnClickListener(v -> loadAdminGroupsChannels());
        audit.setOnClickListener(v -> loadAdminAudit());
        back.setOnClickListener(v -> showUsers());
    }

    private void loadAdminUsers() {
        baseScreen("مدیریت کاربران");
        TextView info=label("برای تغییر وضعیت هر کاربر روی ردیف او بزن.",13,MUTED,false); body.addView(info);
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Button back=button("بازگشت به پنل مالک"); body.addView(back); back.setOnClickListener(v -> showOwnerPanel());
        io.execute(() -> {
            try {
                JSONArray rows=ownerCall(new JSONObject().put("action","list_users")).optJSONArray("users");
                runOnUiThread(() -> {
                    list.removeAllViews();
                    if(rows==null || rows.length()==0){list.addView(label("کاربری ثبت نشده است.",14,MUTED,false));return;}
                    for(int i=0;i<rows.length();i++){
                        JSONObject u=rows.optJSONObject(i); if(u==null) continue;
                        String flags=(u.optBoolean("is_verified")?"✓ تأییدشده  ":"")+
                            (u.optBoolean("is_premium")?"Premium  ":"")+
                            (u.optBoolean("is_banned")?"مسدود":"فعال");
                        LinearLayout row=new LinearLayout(this); row.setOrientation(LinearLayout.VERTICAL);
                        row.setPadding(dp(12),dp(10),dp(12),dp(10)); row.setBackgroundColor(PANEL);
                        row.addView(label(u.optString("display_name",u.optString("username")),16,TEXT,true));
                        row.addView(label("@"+u.optString("username")+"  •  "+u.optString("telegram_username"),12,MUTED,false));
                        row.addView(label("نقش: "+u.optString("role")+"  |  "+flags,12,MUTED,false));
                        list.addView(row,new LinearLayout.LayoutParams(-1,-2)); list.addView(space(6));
                        row.setOnClickListener(v -> showUserActions(u));
                    }
                });
            } catch(Exception e){runOnUiThread(() -> toast(message(e)));}
        });
    }

    private void showUserActions(JSONObject u) {
        String id=u.optString("id");
        String[] actions={
            u.optBoolean("is_verified")?"برداشتن تیک تأیید":"دادن تیک تأیید",
            u.optBoolean("is_premium")?"لغو Premium":"فعال‌کردن Premium",
            u.optBoolean("is_banned")?"رفع مسدودی":"مسدودکردن کاربر",
            "تغییر نقش: "+("admin".equals(u.optString("role"))?"کاربر عادی":"مدیر")
        };
        new android.app.AlertDialog.Builder(this).setTitle("@"+u.optString("username"))
            .setItems(actions,(dialog,which)->{
                try {
                    JSONObject patch=new JSONObject().put("action","update_user").put("target_id",id);
                    if(which==0) patch.put("is_verified",!u.optBoolean("is_verified"));
                    if(which==1) patch.put("is_premium",!u.optBoolean("is_premium"));
                    if(which==2) patch.put("is_banned",!u.optBoolean("is_banned"));
                    if(which==3) patch.put("role","admin".equals(u.optString("role"))?"user":"admin");
                    io.execute(()->{
                        try { ownerCall(patch); runOnUiThread(()->{toast("تغییرات ذخیره شد.");loadAdminUsers();}); }
                        catch(Exception e){runOnUiThread(()->toast(message(e)));}
                    });
                } catch(Exception e){toast(message(e));}
            }).setNegativeButton("انصراف",null).show();
    }

    private void loadAdminReports() {
        baseScreen("گزارش‌های کاربران");
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Button back=button("بازگشت به پنل مالک"); body.addView(back); back.setOnClickListener(v -> showOwnerPanel());
        io.execute(()->{
            try {
                JSONArray rows=ownerCall(new JSONObject().put("action","list_reports")).optJSONArray("reports");
                runOnUiThread(()->{
                    list.removeAllViews();
                    if(rows==null || rows.length()==0){list.addView(label("گزارشی ثبت نشده است.",14,MUTED,false));return;}
                    for(int i=0;i<rows.length();i++){
                        JSONObject r=rows.optJSONObject(i); if(r==null)continue;
                        JSONObject m=r.optJSONObject("message");
                        String preview=m==null?"بدون پیام پیوست":m.optString("content","").replace("\n"," ");
                        TextView item=label("وضعیت: "+r.optString("status")+"\nعلت: "+r.optString("reason")+"\n"+preview,13,TEXT,false);
                        item.setPadding(dp(12),dp(12),dp(12),dp(12)); item.setBackgroundColor(PANEL);
                        list.addView(item,new LinearLayout.LayoutParams(-1,-2)); list.addView(space(6));
                        item.setOnClickListener(v->showReportActions(r));
                    }
                });
            }catch(Exception e){runOnUiThread(()->toast(message(e)));}
        });
    }

    private void showReportActions(JSONObject r) {
        String[] statuses={"باز","در حال بررسی","رسیدگی‌شده","ردشده"};
        String[] values={"open","reviewing","resolved","dismissed"};
        new android.app.AlertDialog.Builder(this).setTitle("تغییر وضعیت گزارش")
            .setItems(statuses,(d,which)->io.execute(()->{
                try { ownerCall(new JSONObject().put("action","set_report_status").put("report_id",r.optString("id")).put("status",values[which]));
                    runOnUiThread(()->{toast("وضعیت گزارش ذخیره شد.");loadAdminReports();});
                }catch(Exception e){runOnUiThread(()->toast(message(e)));}
            })).setNegativeButton("انصراف",null).show();
    }

    private void loadAdminGroupsChannels() {
        baseScreen("گروه‌ها و کانال‌ها");
        TextView info=label("ایجاد گروه یا کانال جدید",14,MUTED,false); body.addView(info);
        Button newGroup=button("ساخت گروه");
        Button newChannel=button("ساخت کانال");
        body.addView(space(10)); body.addView(newGroup); body.addView(space(8)); body.addView(newChannel);
        TextView summary=label("در حال دریافت اطلاعات...",13,MUTED,false); body.addView(space(14)); body.addView(summary);
        Button back=button("بازگشت به پنل مالک"); body.addView(space(16)); body.addView(back);
        newGroup.setOnClickListener(v -> promptCreateSpace(false));
        newChannel.setOnClickListener(v -> promptCreateSpace(true));
        back.setOnClickListener(v -> showOwnerPanel());
        io.execute(()->{
            try {
                JSONObject data=ownerCall(new JSONObject().put("action","list_groups_channels"));
                int gc=data.optJSONArray("groups")==null?0:data.optJSONArray("groups").length();
                int cc=data.optJSONArray("channels")==null?0:data.optJSONArray("channels").length();
                runOnUiThread(()->summary.setText("تعداد گروه‌ها: "+gc+"\nتعداد کانال‌ها: "+cc));
            }catch(Exception e){runOnUiThread(()->summary.setText(message(e)));}
        });
    }

    private void promptCreateSpace(boolean channel) {
        EditText titleInput=field("نام "+(channel?"کانال":"گروه"));
        EditText descriptionInput=field("توضیحات (اختیاری)");
        LinearLayout box=new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20),dp(8),dp(20),dp(4)); box.addView(titleInput); box.addView(space(8)); box.addView(descriptionInput);
        new android.app.AlertDialog.Builder(this).setTitle(channel?"ساخت کانال":"ساخت گروه").setView(box)
            .setPositiveButton("ساخت",(d,w)->io.execute(()->{
                try {
                    ownerCall(new JSONObject().put("action",channel?"create_channel":"create_group")
                        .put("title",titleInput.getText().toString().trim())
                        .put("description",descriptionInput.getText().toString().trim()).put("is_private",true));
                    runOnUiThread(()->{toast("ایجاد شد.");loadAdminGroupsChannels();});
                }catch(Exception e){runOnUiThread(()->toast(message(e)));}
            })).setNegativeButton("انصراف",null).show();
    }

    private void loadAdminAudit() {
        baseScreen("گزارش فعالیت مدیر");
        ScrollView scroll=new ScrollView(this);
        LinearLayout list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list);
        body.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        Button back=button("بازگشت به پنل مالک"); body.addView(back); back.setOnClickListener(v -> showOwnerPanel());
        io.execute(()->{
            try {
                JSONArray rows=ownerCall(new JSONObject().put("action","list_audit_logs")).optJSONArray("logs");
                runOnUiThread(()->{
                    list.removeAllViews();
                    if(rows==null || rows.length()==0){list.addView(label("هنوز فعالیت مدیریتی ثبت نشده است.",14,MUTED,false));return;}
                    for(int i=0;i<rows.length();i++){
                        JSONObject log=rows.optJSONObject(i); if(log==null)continue;
                        list.addView(label(log.optString("action")+"\n"+log.optString("metadata")+"\n"+log.optString("created_at"),12,TEXT,false));
                        list.addView(space(8));
                    }
                });
            }catch(Exception e){runOnUiThread(()->toast(message(e)));}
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
    private android.graphics.drawable.GradientDrawable round(int color,int radius){android.graphics.drawable.GradientDrawable d=new android.graphics.drawable.GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    private EditText field(String hint){EditText e=new EditText(this);e.setSingleLine(true);e.setHint(hint);e.setTextColor(TEXT);e.setHintTextColor(MUTED);e.setPadding(dp(14),0,dp(14),0);e.setBackgroundColor(PANEL);return e;}
    private TextView label(String s,int size,int color,boolean bold){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextColor(TEXT);b.setAllCaps(false);b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(BLUE));return b;}
    private View space(int h){View v=new View(this);v.setLayoutParams(new LinearLayout.LayoutParams(1,dp(h)));return v;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+0.5f);}
    private void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    @Override protected void onDestroy(){super.onDestroy();if(poller!=null)handler.removeCallbacks(poller);io.shutdownNow();}
}
