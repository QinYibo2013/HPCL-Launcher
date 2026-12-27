// SPDX-License-Identifier: GPL-3.0-or-later
#include "java.hpp"
#include <process.h>
#include <uxtheme.h>

constexpr UINT STEP=WM_APP+1,FINISH=WM_APP+2;
enum Source { JAVA_BUNDLE, JAVA_LOCAL, JAVA_MANUAL };

static bool valid(const S& s){
    return s.size()>=3&&s.size()<=16&&s.find_first_not_of(
        L"abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789_")==S::npos;
}
static S systemName(){
    SYSTEM_INFO info{};GetNativeSystemInfo(&info);
    if(info.wProcessorArchitecture!=PROCESSOR_ARCHITECTURE_AMD64)fail(L"此启动程序仅适用于 Windows x64");
    OSVERSIONINFOEXW v{};v.dwOSVersionInfoSize=sizeof(v);
    using GetVersionFn=LONG(WINAPI*)(OSVERSIONINFOEXW*);
    auto fn=reinterpret_cast<GetVersionFn>(GetProcAddress(GetModuleHandleW(L"ntdll.dll"),"RtlGetVersion"));
    if(!fn||fn(&v)!=0)return L"Windows x64";
    S version=to_wstring(v.dwMajorVersion)+L"."+to_wstring(v.dwMinorVersion);
    if(v.dwMajorVersion==6){
        if(v.dwMinorVersion==1)version=v.wServicePackMajor?L"7 SP1":L"7";
        if(v.dwMinorVersion==2)version=L"8";
        if(v.dwMinorVersion==3)version=L"8.1";
    }else if(v.dwMajorVersion==10)version=v.dwBuildNumber>=22000?L"11":L"10";
    return L"Windows "+version+L" 64 位 ("+to_wstring(v.dwBuildNumber)+L")";
}
static bool darkTheme(){
    DWORD light=1,size=sizeof light;
    HIGHCONTRASTW hc{};hc.cbSize=sizeof hc;
    if(SystemParametersInfoW(SPI_GETHIGHCONTRAST,sizeof hc,&hc,0)&&(hc.dwFlags&HCF_HIGHCONTRASTON))return false;
    RegGetValueW(HKEY_CURRENT_USER,L"Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize",
        L"AppsUseLightTheme",RRF_RT_REG_DWORD,nullptr,&light,&size);
    return !light;
}
static void copyMessage(HWND w,const S& text){
    if(!OpenClipboard(w))return;
    auto bytes=(text.size()+1)*sizeof(wchar_t);
    auto h=GlobalAlloc(GMEM_MOVEABLE,bytes);
    if(h){
        if(void* p=GlobalLock(h)){
            memcpy(p,text.c_str(),bytes);GlobalUnlock(h);EmptyClipboard();
            if(SetClipboardData(CF_UNICODETEXT,h))h=nullptr;
        }
        if(h)GlobalFree(h);
    }
    CloseClipboard();
}
struct Session {
    Package package;
    S os=systemName(),key,user,manual,policy,details,error,report;
    Handle cancel{CreateEventW(nullptr,TRUE,FALSE,nullptr)},worker;
    HWND w=nullptr;
    bool bundled=false,detecting=false,recheck=false,ready=false;
    Runtime game;
    bool close=false,hostStarted=false,dark=darkTheme();
    HBRUSH background=CreateSolidBrush(dark?RGB(36,39,45):RGB(249,250,252));
    HICON custom=nullptr;
    explicit Session(S exe):package(exe){
        key=L"Software\\HPCL\\Compat\\"+package.root.substr(package.root.find_last_of(L'\\')+1);
        if(!cancel.h)fail(L"无法创建取消事件");
    }
    ~Session(){if(custom)DestroyIcon(custom);DeleteObject(background);}
    void saveName(){

        HKEY k;
        if(RegCreateKeyExW(HKEY_CURRENT_USER,key.c_str(),0,nullptr,0,KEY_SET_VALUE,nullptr,&k,nullptr))return;
        if(IsDlgButtonChecked(w,106)==BST_CHECKED)
            RegSetValueExW(k,L"LastName",0,REG_SZ,(BYTE*)user.c_str(),DWORD((user.size()+1)*sizeof(wchar_t)));
        else RegDeleteValueW(k,L"LastName");
        RegCloseKey(k);
    }
    void busy(bool running){
        EnableWindow(GetDlgItem(w,IDOK),ready&&!running);
        for(int id:{107,108})EnableWindow(GetDlgItem(w,id),!running);
        for(int id:{105,106})EnableWindow(GetDlgItem(w,id),!running);
        for(int id:{114,115})ShowWindow(GetDlgItem(w,id),!running&&!report.empty()?SW_SHOW:SW_HIDE);
    }
    void init(){
        SetWindowTextW(w,package.title.c_str());
        SetDlgItemTextW(w,102,package.title.c_str());
        SetDlgItemTextW(w,103,(L"Minecraft "+package.game+L" · "+package.loader).c_str());
        SetDlgItemTextW(w,109,(os+L"\r\n游戏需要 64 位 Java ≥ "+to_wstring(package.minimum)).c_str());
        HICON icon=LoadIconW(GetModuleHandleW(nullptr),MAKEINTRESOURCEW(1));
        for(auto& e:package.entries)if(e.name==L"icon.png"&&e.size){
            Bytes bytes(e.size);seek(package.file,e.offset);readAll(package.file,bytes.data(),DWORD(e.size));
            Sha hash;hash.feed(bytes.data(),DWORD(e.size));
            if(hash.finish()==e.digest){
                custom=CreateIconFromResourceEx(bytes.data(),DWORD(e.size),TRUE,0x30000,
                    GetSystemMetrics(SM_CXICON),GetSystemMetrics(SM_CYICON),LR_DEFAULTCOLOR);
                if(custom)icon=custom;
            }
        }
        SendMessageW(w,WM_SETICON,ICON_BIG,(LPARAM)icon);
        SendMessageW(w,WM_SETICON,ICON_SMALL,(LPARAM)icon);
        SendDlgItemMessageW(w,101,STM_SETICON,(WPARAM)icon,0);
        for(const auto& e:package.entries)if(lower(e.name)==L"runtime\\bin\\java.exe"&&e.size)bundled=true;
        if(bundled)SendDlgItemMessageW(w,107,CB_ADDSTRING,0,(LPARAM)L"包内 Java");
        for(auto s:{L"本机 Java",L"手动选择 Java"})SendDlgItemMessageW(w,107,CB_ADDSTRING,0,(LPARAM)s);
        SendDlgItemMessageW(w,107,CB_SETCURSEL,0,0);
        wchar_t saved[MAX_PATH]{};DWORD bytes=sizeof saved;
        if(!RegGetValueW(HKEY_CURRENT_USER,key.c_str(),L"JavaPath",RRF_RT_REG_SZ,nullptr,saved,&bytes)&&regular(saved))
            manual=saved;
        SendDlgItemMessageW(w,105,EM_SETLIMITTEXT,64,0);
        wchar_t last[17]{};DWORD size=sizeof last;
        if(!RegGetValueW(HKEY_CURRENT_USER,key.c_str(),L"LastName",RRF_RT_REG_SZ,nullptr,last,&size)&&valid(last)){
            SetDlgItemTextW(w,105,last);CheckDlgButton(w,106,BST_CHECKED);
        }
        detect();SetFocus(GetDlgItem(w,105));
    }
    void selectJava(){
        wchar_t file[MAX_PATH]{};OPENFILENAMEW pick{};pick.lStructSize=sizeof pick;
        pick.hwndOwner=w;pick.lpstrFilter=L"Java (java.exe, javaw.exe)\0java.exe;javaw.exe\0\0";pick.lpstrFile=file;
        pick.nMaxFile=MAX_PATH;pick.Flags=OFN_FILEMUSTEXIST|OFN_PATHMUSTEXIST|OFN_NOCHANGEDIR;
        if(GetOpenFileNameW(&pick)){
            manual=file;
            detect();
        }
    }
    int source() const {
        return int(SendDlgItemMessageW(w,107,CB_GETCURSEL,0,0))+(bundled?0:1);
    }
    void launchWorker(){
        ResetEvent(cancel);
        worker.h=reinterpret_cast<HANDLE>(_beginthreadex(nullptr,0,run,this,0,nullptr));
        if(!worker.h){busy(false);SetDlgItemTextW(w,109,L"无法创建后台线程，请检查可用内存。");}
    }
    void detect(){
        ready=false;report.clear();busy(false);
        int selected=source();
        ShowWindow(GetDlgItem(w,108),selected==JAVA_MANUAL?SW_SHOW:SW_HIDE);
        if(worker.h){recheck=true;SetEvent(cancel);return;}
        detecting=true;game=Runtime{};error.clear();details=os+L"\r\n";
        policy=selected==JAVA_BUNDLE?L"bundled":selected==JAVA_LOCAL?L"local":L"manual";
        if(selected==JAVA_MANUAL&&manual.empty()){
            SetDlgItemTextW(w,109,L"请选择 java.exe 或 javaw.exe。");return;
        }
        SetDlgItemTextW(w,109,selected==JAVA_LOCAL?L"正在检测本机 Java 环境……":
            selected==JAVA_BUNDLE?L"正在准备包内 Java……":L"正在检测所选 Java……");
        launchWorker();
    }
    void detected(){
        ready=true;
        S label=policy==L"bundled"?L"已检测到包内 Java ":policy==L"local"?L"已自动选择本机 Java ":L"已选择 Java ";
        if(policy==L"manual"){
            HKEY k;
            if(!RegCreateKeyExW(HKEY_CURRENT_USER,key.c_str(),0,nullptr,0,KEY_SET_VALUE,nullptr,&k,nullptr)){
                RegSetValueExW(k,L"JavaPath",0,REG_SZ,(BYTE*)manual.c_str(),DWORD((manual.size()+1)*sizeof(wchar_t)));
                RegCloseKey(k);
            }
        }
        label+=to_wstring(game.major)+L"（64 位）";
        if(policy==L"manual")label+=L"\r\n"+manual;
        SetDlgItemTextW(w,109,label.c_str());
        busy(false);
    }
    void execute(){
        auto progress=[&](bool cached,int pct){PostMessageW(w,STEP,cached?1:0,pct);};
        if(detecting){
            if(policy==L"bundled")prepare(package,cancel,true,progress);
            for(auto r:candidates(package,policy==L"manual"?manual:S{},policy)){
                cancelled(cancel);
                if(probe(r,cancel)){
                    details+=r.summary()+L"\r\n";
                    if(r.major>=package.minimum&&(game.exe.empty()||r.major<game.major))game=r;
                    if(game.major==package.minimum)break;
                }else details+=L"无法运行或架构不符 · "+r.exe+L"\r\n";
            }
            if(game.exe.empty())fail(L"未检测到符合要求的 Java，此游戏需要 64 位 Java "+
                to_wstring(package.minimum)+L" 或更高版本。",ERROR_BAD_ENVIRONMENT);
            return;
        }
        prepare(package,cancel,false,progress);
        PostMessageW(w,STEP,3,0);
        runGame(package,game,user,cancel,w);
    }
    static unsigned __stdcall run(void* ptr){
        auto& self=*static_cast<Session*>(ptr);
        DWORD code=0;
        try{self.execute();}
        catch(const Failure& e){code=e.code?e.code:ERROR_INVALID_DATA;self.error=e.message;}
        catch(...){code=ERROR_GEN_FAILURE;self.error=L"启动失败，请检查系统资源和安装包";}
        // Never persist process arguments, profile details, user paths or child output.
        Handle log(CreateFileW((self.package.root+L"\\compat.log").c_str(),FILE_APPEND_DATA,FILE_SHARE_READ,
            nullptr,OPEN_ALWAYS,FILE_FLAG_OPEN_REPARSE_POINT,nullptr));
        if(log.h!=INVALID_HANDLE_VALUE){
            BY_HANDLE_FILE_INFORMATION info{};
            if(GetFileInformationByHandle(log,&info)&&info.nNumberOfLinks==1&&!(info.dwFileAttributes&FILE_ATTRIBUTE_REPARSE_POINT)){
                auto line=std::to_string(GetTickCount64())+" shell result="+std::to_string(code)+"\r\n";
                DWORD n;WriteFile(log,line.data(),DWORD(line.size()),&n,nullptr);
            }
        }
        PostMessageW(self.w,FINISH,code,0);return 0;
    }
    void start(){
        if(!ready)return;
        wchar_t name[65]{};GetDlgItemTextW(w,105,name,65);
        user=name;
        if(!valid(user)){
            SetDlgItemTextW(w,109,L"用户名须为 3～16 个英文字母、数字或下划线。");SetFocus(GetDlgItem(w,105));return;
        }
        detecting=false;
        saveName();details+=L"\r\n日志："+package.root+L"\\compat.log\r\n";report.clear();error.clear();
        busy(true);
        SetDlgItemTextW(w,109,L"正在检查运行环境……");
        launchWorker();
    }
    INT_PTR handle(UINT msg,WPARAM wp,LPARAM lp){
        switch(msg){
        case WM_INITDIALOG:init();return FALSE;
        case WM_CTLCOLORDLG:return (INT_PTR)background;
        case WM_CTLCOLORSTATIC:
            SetBkMode((HDC)wp,TRANSPARENT);
            SetTextColor((HDC)wp,dark?RGB(235,236,240):RGB(33,45,60));return (INT_PTR)background;
        case WM_COMMAND:
            if(LOWORD(wp)!=IDCANCEL){
                if(LOWORD(wp)==107&&HIWORD(wp)==CBN_SELCHANGE){detect();return TRUE;}
                if(worker.h)return TRUE;
                switch(LOWORD(wp)){
                case IDOK:start();break;
                case 108:if(source()==JAVA_MANUAL)selectJava();break;
                case 114:MessageBoxW(w,report.c_str(),L"诊断与日志位置",MB_OK);break;
                case 115:copyMessage(w,report);break;
                default:return FALSE;
                }
                return TRUE;
            }
            [[fallthrough]];
        case WM_CLOSE:
            if(worker.h){close=true;SetEvent(cancel);SetDlgItemTextW(w,109,L"正在关闭……");}
            else EndDialog(w,0);
            return TRUE;
        case STEP:{
            const wchar_t* steps[]={L"正在释放游戏文件……",L"正在检查文件完整性……",L"正在检测 Java……",
                                    L"正在启动 Minecraft……",L"正在运行 Minecraft……"};
            if(wp>4)return FALSE;
            if(wp<2)SendDlgItemMessageW(w,113,PBM_SETPOS,lp,0);
            if(wp==4){hostStarted=true;SetDlgItemTextW(w,IDCANCEL,L"关闭窗口");ShowWindow(w,SW_HIDE);}
            SetDlgItemTextW(w,109,steps[wp]);return TRUE;
        }
        case FINISH:
            WaitForSingleObject(worker,INFINITE);worker.close();
            if(close){EndDialog(w,0);return TRUE;}
            if(recheck){recheck=false;detect();return TRUE;}
            if(!wp){if(detecting)detected();else EndDialog(w,0);return TRUE;}
            if(hostStarted){ShowWindow(w,SW_RESTORE);hostStarted=false;}
            report=error+L" ("+to_wstring(wp)+L")\r\n"+details;
            SetDlgItemTextW(w,109,error.c_str());
            SetDlgItemTextW(w,IDCANCEL,L"取消");busy(false);
            return TRUE;
        }
        return FALSE;
    }
    static INT_PTR CALLBACK proc(HWND w,UINT msg,WPARAM wp,LPARAM lp){
        Session* s=reinterpret_cast<Session*>(GetWindowLongPtrW(w,DWLP_USER));
        if(msg==WM_INITDIALOG){s=reinterpret_cast<Session*>(lp);s->w=w;SetWindowLongPtrW(w,DWLP_USER,lp);}
        if(!s)return FALSE;
        try{return s->handle(msg,wp,lp);}
        catch(...){MessageBoxW(w,L"无法初始化界面或读取文件。",L"HPCL",MB_ICONERROR);if(!s->worker.h)EndDialog(w,1);}
        return TRUE;
    }
};
int WINAPI wWinMain(HINSTANCE h,HINSTANCE,LPWSTR,int){
    SetErrorMode(SEM_FAILCRITICALERRORS|SEM_NOGPFAULTERRORBOX|SEM_NOOPENFILEERRORBOX);
    INITCOMMONCONTROLSEX ic{sizeof ic,ICC_STANDARD_CLASSES|ICC_PROGRESS_CLASS};InitCommonControlsEx(&ic);
    try{
        wchar_t file[MAX_PATH]{};DWORD size=GetModuleFileNameW(nullptr,file,MAX_PATH);
        if(!size||size>=MAX_PATH)fail(L"请将游戏放到较短的目录");
        // Child probes inherit a clean Java environment; do not load JVM agents from shell settings.
        for(auto key:{L"JAVA_TOOL_OPTIONS",L"_JAVA_OPTIONS",L"JDK_JAVA_OPTIONS",L"CLASSPATH"})
            SetEnvironmentVariableW(key,nullptr);
        Session session(file);
        auto result=DialogBoxParamW(h,MAKEINTRESOURCEW(100),nullptr,Session::proc,(LPARAM)&session);
        if(result==-1)fail(L"无法创建启动窗口",GetLastError());
        return int(result);
    }catch(const Failure& e){MessageBoxW(nullptr,e.message.c_str(),L"HPCL",MB_ICONERROR);}
    catch(...){MessageBoxW(nullptr,L"无法读取游戏包，请重新下载。",L"HPCL",MB_ICONERROR);}
    return 1;
}
