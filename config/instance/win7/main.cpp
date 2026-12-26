// SPDX-License-Identifier: GPL-3.0-or-later
#include "java.hpp"
#include <process.h>
#include <uxtheme.h>

constexpr UINT STEP=WM_APP+1,FINISH=WM_APP+2;
const S policies[]={L"bundled",L"ask",L"local"};
const S types[]={L"local",L"microsoft",L"external"};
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
    S os=systemName(),key,user,manual,policy,type,details,error,report;
    Handle cancel{CreateEventW(nullptr,TRUE,FALSE,nullptr)},worker;
    HWND w=nullptr;
    bool close=false,hostStarted=false,dark=darkTheme();
    HBRUSH background=CreateSolidBrush(dark?RGB(36,39,45):RGB(249,250,252));
    HICON custom=nullptr;
    explicit Session(S exe):package(exe){
        key=L"Software\\HPCL\\Compat\\"+package.root.substr(package.root.find_last_of(L'\\')+1);
        if(!cancel.h)fail(L"无法创建取消事件");
    }
    ~Session(){if(custom)DestroyIcon(custom);DeleteObject(background);}
    void saveName(){
        if(type!=L"local")return;
        HKEY k;
        if(RegCreateKeyExW(HKEY_CURRENT_USER,key.c_str(),0,nullptr,0,KEY_SET_VALUE,nullptr,&k,nullptr))return;
        if(IsDlgButtonChecked(w,106)==BST_CHECKED)
            RegSetValueExW(k,L"LastName",0,REG_SZ,(BYTE*)user.c_str(),DWORD((user.size()+1)*sizeof(wchar_t)));
        else RegDeleteValueW(k,L"LastName");
        RegCloseKey(k);
    }
    void busy(bool running){
        for(int id:{IDOK,104,107,108})EnableWindow(GetDlgItem(w,id),!running);
        for(int id:{105,106})EnableWindow(GetDlgItem(w,id),!running&&SendDlgItemMessageW(w,104,CB_GETCURSEL,0,0)==0);
        for(int id:{114,115})ShowWindow(GetDlgItem(w,id),!running&&!report.empty()?SW_SHOW:SW_HIDE);
    }
    void init(){
        SetWindowTextW(w,package.title.c_str());
        SetDlgItemTextW(w,102,package.title.c_str());
        SetDlgItemTextW(w,103,(L"Minecraft "+package.game+L" · "+package.loader).c_str());
        SetDlgItemTextW(w,109,(os+L"\r\n启动器需要 Java 17+，游戏至少需要 Java "+to_wstring(package.minimum)).c_str());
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
        for(auto s:{L"本地账户",L"微软账户",L"外置登录"})SendDlgItemMessageW(w,104,CB_ADDSTRING,0,(LPARAM)s);
        for(auto s:{L"优先包内 Java",L"每次询问",L"优先本机 Java"})SendDlgItemMessageW(w,107,CB_ADDSTRING,0,(LPARAM)s);
        SendDlgItemMessageW(w,104,CB_SETCURSEL,0,0);
        SendDlgItemMessageW(w,107,CB_SETCURSEL,package.policy==L"ask"?1:package.policy==L"local"?2:0,0);
        SendDlgItemMessageW(w,105,EM_SETLIMITTEXT,64,0);
        wchar_t last[17]{};DWORD size=sizeof last;
        if(!RegGetValueW(HKEY_CURRENT_USER,key.c_str(),L"LastName",RRF_RT_REG_SZ,nullptr,last,&size)&&valid(last)){
            SetDlgItemTextW(w,105,last);CheckDlgButton(w,106,BST_CHECKED);
        }
        busy(false);SetFocus(GetDlgItem(w,105));
    }
    void selectJava(){
        wchar_t file[MAX_PATH]{};OPENFILENAMEW pick{};pick.lStructSize=sizeof pick;
        pick.hwndOwner=w;pick.lpstrFilter=L"Java (java.exe)\0java.exe\0\0";pick.lpstrFile=file;
        pick.nMaxFile=MAX_PATH;pick.Flags=OFN_FILEMUSTEXIST|OFN_PATHMUSTEXIST|OFN_NOCHANGEDIR;
        if(GetOpenFileNameW(&pick)){
            manual=file;
            if(SendDlgItemMessageW(w,107,CB_GETCOUNT,0,0)>3)SendDlgItemMessageW(w,107,CB_DELETESTRING,3,0);
            SendDlgItemMessageW(w,107,CB_ADDSTRING,0,(LPARAM)file);SendDlgItemMessageW(w,107,CB_SETCURSEL,3,0);
            SetDlgItemTextW(w,109,file);
        }
    }
    void execute(){
        auto progress=[&](bool cached,int pct){PostMessageW(w,STEP,cached?1:0,pct);};
        // Validate only the portable JVM before probing. Do not unpack the game on Java failure.
        prepare(package,cancel,true,progress);
        PostMessageW(w,STEP,2,0);
        Runtime host,game;
        for(auto r:candidates(package,manual,policy)){
            cancelled(cancel);
            if(probe(r,cancel)){
                details+=L"\r\n"+r.summary()+L"\r\n";
                if(host.exe.empty()&&r.major>=17)host=r;
                if(game.exe.empty()&&r.major>=package.minimum&&(manual.empty()||lower(r.exe)==lower(manual)))game=r;
            }else details+=L"\r\n无法运行或架构不符 · "+r.exe+L"\r\n";
            if(!game.exe.empty()&&!host.exe.empty())break;
        }
        if(host.exe.empty()||game.exe.empty()){
            fail(os+L" · Java 运行环境不兼容\r\n"+(host.exe.empty()?S(L"启动器需要可运行的 64 位 Java 17+"):
                 L"请选择可运行的 64 位 Java "+to_wstring(package.minimum)+L" 或更高版本"),ERROR_BAD_ENVIRONMENT);
        }
        prepare(package,cancel,false,progress);
        PostMessageW(w,STEP,3,0);
        runHPCL(package,host,game,policy,type,user,cancel,w);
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
        int choice=int(SendDlgItemMessageW(w,104,CB_GETCURSEL,0,0));
        int java=int(SendDlgItemMessageW(w,107,CB_GETCURSEL,0,0));
        if(choice<0||choice>2||java<0||java>3)return;
        wchar_t name[65]{};GetDlgItemTextW(w,105,name,65);
        type=types[choice];user=choice==0?S(name):S();
        if(type==L"local"&&!valid(user)){
            SetDlgItemTextW(w,109,L"用户名须为 3～16 个英文字母、数字或下划线。");SetFocus(GetDlgItem(w,105));return;
        }
        if(java!=3)manual.clear();
        policy=java==3?L"local":policies[java];
        saveName();details=os+L"\r\n日志："+package.root+L"\\compat.log\r\n";report.clear();error.clear();
        ResetEvent(cancel);busy(true);
        SetDlgItemTextW(w,109,L"正在检查运行环境……");
        worker.h=reinterpret_cast<HANDLE>(_beginthreadex(nullptr,0,run,this,0,nullptr));
        if(!worker.h){busy(false);SetDlgItemTextW(w,109,L"无法创建后台线程，请检查可用内存。");}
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
                if(worker.h)return TRUE;
                switch(LOWORD(wp)){
                case 104:if(HIWORD(wp)==CBN_SELCHANGE)busy(false);break;
                case IDOK:start();break;
                case 108:selectJava();break;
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
                                    L"正在准备游戏环境……",L"正在检查游戏和依赖……"};
            if(wp>4)return FALSE;
            if(wp<2)SendDlgItemMessageW(w,113,PBM_SETPOS,lp,0);
            if(wp==4){hostStarted=true;SetDlgItemTextW(w,IDCANCEL,L"关闭窗口");ShowWindow(w,SW_HIDE);}
            SetDlgItemTextW(w,109,steps[wp]);return TRUE;
        }
        case FINISH:
            WaitForSingleObject(worker,INFINITE);worker.close();
            if(close||!wp){EndDialog(w,0);return TRUE;}
            if(hostStarted){ShowWindow(w,SW_RESTORE);hostStarted=false;}
            report=error+L" ("+to_wstring(wp)+L")\r\n"+details;
            SetDlgItemTextW(w,109,(error+L" ("+to_wstring(wp)+L")").c_str());
            SetDlgItemTextW(w,IDOK,L"重新检测");SetDlgItemTextW(w,IDCANCEL,L"退出");busy(false);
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
    }catch(const Failure& e){MessageBoxW(nullptr,(e.message+L" ("+to_wstring(e.code)+L")").c_str(),L"HPCL",MB_ICONERROR);}
    catch(...){MessageBoxW(nullptr,L"无法读取游戏包，请重新下载。",L"HPCL",MB_ICONERROR);}
    return 1;
}
