// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include "package.hpp"
#include <sstream>
#include <map>

inline S env(const wchar_t* key){
    DWORD n=GetEnvironmentVariableW(key,nullptr,0);
    if(!n)return {};
    S value(n,0);DWORD size=GetEnvironmentVariableW(key,value.data(),n);
    if(size>=n)return {};
    value.resize(size);return value;
}
inline S quote(const S& s){
    S out=L"\"";size_t slashes=0;
    for(wchar_t c:s){
        if(c==L'\\'){++slashes;continue;}
        if(c==L'"')out.append(slashes+1,L'\\');
        out.append(slashes,L'\\');slashes=0;out+=c;
    }
    out.append(2*slashes,L'\\');return out+L"\"";
}
struct Runtime {
    S exe,vendor,build,arch,source;
    int major=0;
    S summary()const{return source+L" · "+vendor+L" "+build+L" · "+arch+L"\r\n"+exe;}
};
inline std::string property(const std::string& data,const std::string& key){
    std::istringstream lines(data);std::string line;
    while(std::getline(lines,line)){
        auto pos=line.find_first_not_of(" \t");
        if(pos==std::string::npos||line.compare(pos,key.size()+3,key+" = "))continue;
        auto s=line.substr(pos+key.size()+3);
        s.resize(s.find_last_not_of(" \t\r\n")+1);
        return s;
    }
    return {};
}
inline S wide(const std::string& s){
    if(s.empty()||s.size()>512)return {};
    S w(s.size(),0);int n=MultiByteToWideChar(CP_ACP,0,s.data(),int(s.size()),w.data(),int(s.size()));
    w.resize(n);return w;
}
inline bool regular(const S& path){
    auto a=GetFileAttributesW(path.c_str());
    return a!=INVALID_FILE_ATTRIBUTES&&!(a&(FILE_ATTRIBUTE_DIRECTORY|FILE_ATTRIBUTE_REPARSE_POINT));
}
// Probe the actual binary without a shell. Drain both output streams while waiting.
inline bool probe(Runtime& r,HANDLE cancel){
    if(!regular(r.exe)||lower(r.exe.substr(r.exe.find_last_of(L'\\')+1))!=L"java.exe")return false;
    try{
        Handle image(openFile(r.exe));
        IMAGE_DOS_HEADER dos{};readAll(image,(BYTE*)&dos,sizeof dos);
        if(dos.e_magic!=IMAGE_DOS_SIGNATURE||dos.e_lfanew<64||U64(dos.e_lfanew)+sizeof(IMAGE_NT_HEADERS64)>length(image))return false;
        seek(image,dos.e_lfanew);IMAGE_NT_HEADERS64 nt{};readAll(image,(BYTE*)&nt,sizeof nt);
        if(nt.Signature!=IMAGE_NT_SIGNATURE||nt.FileHeader.Machine!=IMAGE_FILE_MACHINE_AMD64)return false;
    }catch(const Failure&){return false;}
    SECURITY_ATTRIBUTES attr{sizeof(SECURITY_ATTRIBUTES),nullptr,TRUE};
    Handle rd,wr;
    if(!CreatePipe(&rd.h,&wr.h,&attr,0))return false;
    if(!SetHandleInformation(rd,HANDLE_FLAG_INHERIT,0))return false;
    Handle input(CreateFileW(L"NUL",GENERIC_READ,FILE_SHARE_READ|FILE_SHARE_WRITE,&attr,OPEN_EXISTING,0,nullptr));
    STARTUPINFOW si{};si.cb=sizeof si;si.dwFlags=STARTF_USESTDHANDLES;
    si.hStdOutput=si.hStdError=wr;si.hStdInput=input;
    PROCESS_INFORMATION pi{};S command=quote(r.exe)+L" -XshowSettings:properties -version";
    auto wd=parent(r.exe);
    if(!CreateProcessW(r.exe.c_str(),command.data(),nullptr,nullptr,TRUE,CREATE_NO_WINDOW,nullptr,wd.c_str(),&si,&pi))return false;
    Handle proc(pi.hProcess),thread(pi.hThread);wr.close();
    ULONGLONG start=GetTickCount64();std::string data;
    for(;;){
        DWORD ready=0,n=0;char chunk[4096];
        bool done=WaitForSingleObject(proc,15)==WAIT_OBJECT_0;
        if(WaitForSingleObject(cancel,0)==WAIT_OBJECT_0||GetTickCount64()-start>10000||data.size()>262144){
            TerminateProcess(proc,ERROR_TIMEOUT);WaitForSingleObject(proc,500);
            cancelled(cancel);return false;
        }
        if(PeekNamedPipe(rd,nullptr,0,nullptr,&ready,nullptr)&&ready){
            if(ReadFile(rd,chunk,std::min<DWORD>(ready,sizeof chunk),&n,nullptr))data.append(chunk,n);
        }else if(done)break;
    }
    DWORD exitCode=1;
    if(!GetExitCodeProcess(proc,&exitCode)||exitCode!=0||property(data,"sun.arch.data.model")!="64")return false;
    auto ver=property(data,"java.specification.version");
    if(ver.rfind("1.",0)==0)ver.erase(0,2);
    r.major=atoi(ver.c_str());r.vendor=wide(property(data,"java.vendor"));
    r.build=wide(property(data,"java.runtime.version"));r.arch=wide(property(data,"os.arch"));
    return r.major>0&&r.major<256&&!r.build.empty()&&!r.vendor.empty()&&(r.arch==L"amd64"||r.arch==L"x86_64");
}
inline std::vector<Runtime> candidates(const Package& p,const S& manual,const S& policy){
    std::vector<Runtime> list;std::set<S> seen;
    auto add=[&](S path,S where=L"本机"){
        if(path.size()>=2 && path.front()==L'"' && path.back()==L'"')path=path.substr(1,path.size()-2);
        if(path.empty()||path.size()>MAX_PATH-1||list.size()>=96)return;
        std::replace(path.begin(),path.end(),L'/',L'\\');
        if(path.size()<3||path[1]!=L':'||path[2]!=L'\\')return;
        if(lower(path.substr(path.find_last_of(L'\\')+1))!=L"java.exe")path+=L"\\bin\\java.exe";
        if(path.size()>=MAX_PATH)return;
        if(regular(path)&&seen.insert(lower(path)).second)list.push_back({path,L"",L"",L"",where,0});
    };
    auto bundled=[&](){
        for(auto& e:p.entries)if(lower(e.name)==L"runtime\\bin\\java.exe")add(p.root+L"\\"+e.name,L"包内");
    };
    add(manual,L"手选");
    if(policy!=L"local")bundled();
    for(auto k:{L"JAVA_HOME",L"JDK_HOME",L"JRE_HOME"})add(env(k));
    for(auto key:{L"SOFTWARE\\JavaSoft\\JDK",L"SOFTWARE\\JavaSoft\\Java Runtime Environment",
                  L"SOFTWARE\\JavaSoft\\Java Development Kit",L"SOFTWARE\\JavaSoft\\JRE"}){
        for(HKEY hive:{HKEY_LOCAL_MACHINE,HKEY_CURRENT_USER}){
            HKEY root;
            if(RegOpenKeyExW(hive,key,0,KEY_READ|KEY_WOW64_64KEY,&root))continue;
            wchar_t version[256]{},path[MAX_PATH]{};
            for(DWORD i=0;i<80;i++){
                DWORD n=256,bytes=sizeof path;
                if(RegEnumKeyExW(root,i,version,&n,nullptr,nullptr,nullptr,nullptr))break;
                if(!RegGetValueW(root,version,L"JavaHome",RRF_RT_REG_SZ,nullptr,path,&bytes))add(path);
            }
            RegCloseKey(root);
        }
    }
    S pf=env(L"ProgramFiles");
    for(auto vendor:{L"Java",L"Eclipse Foundation",L"AdoptOpenJDK",L"Azul Systems",L"OpenJDK",L"Microsoft",L"Eclipse Adoptium",L"Amazon Corretto",L"Zulu",L"BellSoft",L"Semeru"}){
        S base=pf+L"\\"+vendor+L"\\";WIN32_FIND_DATAW d{};
        HANDLE h=FindFirstFileW((base+L"*").c_str(),&d);
        if(h==INVALID_HANDLE_VALUE)continue;
        do{
            if((d.dwFileAttributes&FILE_ATTRIBUTE_DIRECTORY)&&d.cFileName[0]!=L'.')add(base+d.cFileName);
        }while(list.size()<64&&FindNextFileW(h,&d));
        FindClose(h);
    }
    std::wistringstream paths(env(L"PATH"));S path;
    while(std::getline(paths,path,L';')&&list.size()<64){
        if(path.size()>=2 && path.front()==L'"' && path.back()==L'"')path=path.substr(1,path.size()-2);
        while(!path.empty() && (path.back()==L'\\'||path.back()==L'/'))path.pop_back();
        S dir=lower(path);
        if(dir.size()>4 && (dir.substr(dir.size()-4)==L"\\bin"||dir.substr(dir.size()-4)==L"/bin"||
                dir.find(L"java")!=S::npos||dir.find(L"jdk")!=S::npos||dir.find(L"jre")!=S::npos))
            add(path+L"\\java.exe");
    }
    if(policy==L"local")bundled();
    return list;
}
// Build a private Unicode environment for the child. Never modify the desktop user's settings.
struct CompareEnv{bool operator()(const S& a,const S& b)const{return _wcsicmp(a.c_str(),b.c_str())<0;}};
inline void runHPCL(const Package& p,const Runtime& host,const Runtime& game,S policy,S type,S user,HANDLE cancel, HWND window){
    std::map<S,S,CompareEnv> settings;
    auto block=GetEnvironmentStringsW();
    if(!block)fail(L"读取环境失败");
    for(auto line=block;*line;line+=wcslen(line)+1){
        S s=line;auto n=s.find(L'=',1);
        if(n!=S::npos)settings[s.substr(0,n)]=s.substr(n+1);
    }
    FreeEnvironmentStringsW(block);
    S data=p.root+L"\\data";directory(data);
    S portable;
    if(p.portable){
        portable=parent(p.exe)+L"\\.minecraft";
        directory(portable,false);directory(portable+L"\\saves",false);
        Sha id;id.feed((const BYTE*)portable.data(),DWORD(portable.size()*sizeof(wchar_t)));
        data+=L"\\"+hex(id.finish()).substr(0,20);directory(data);
    }
    for(auto key:{L"JAVA_TOOL_OPTIONS",L"_JAVA_OPTIONS",L"JDK_JAVA_OPTIONS",L"CLASSPATH"})settings.erase(key);
    if(portable.empty()){
        portable=data+L"\\.minecraft";
        directory(portable);
    }
    settings[L"HPCL_LOCAL_HOME"]=data+L"\\.hpcl";
    settings[L"HPCL_USER_HOME"]=data+L"\\user";
    // Keep the original directory identity; use its existing DOS alias only for legacy JVMs.
    wchar_t alias[MAX_PATH]{};
    DWORD chars=GetShortPathNameW(portable.c_str(),alias,MAX_PATH);
    settings[L"HPCL_PORTABLE_MINECRAFT"]=(chars&&chars<MAX_PATH)?S(alias):portable;
    settings[L"HPCL_INSTANCE_JAVA"]=policy;
    settings[L"HPCL_COMPAT_JAVA"]=game.exe;
    settings[L"HPCL_COMPAT_TITLE"]=p.title;
    settings[L"HPCL_COMPAT_JVM"]=p.jvmArgs;
    settings[L"HPCL_COMPAT_ARGS"]=p.gameArgs;
    settings[L"HPCL_COMPAT_USER"]=user;
    settings[L"HPCL_COMPAT_ACCOUNT"]=type;
    settings[L"JAVA_HOME"]=parent(parent(host.exe));
    std::vector<wchar_t> vars;
    for(auto& part:settings){
        S entry=part.first+L"="+part.second;
        vars.insert(vars.end(),entry.begin(),entry.end());vars.push_back(0);
    }
    vars.push_back(0);
    S cmd=quote(host.exe)+L" -jar "+quote(p.root+L"\\HPCL.jar");
    STARTUPINFOW si{};si.cb=sizeof si;PROCESS_INFORMATION pi{};
    cancelled(cancel);
    ok(CreateProcessW(host.exe.c_str(),cmd.data(),nullptr,nullptr,FALSE,CREATE_NO_WINDOW|CREATE_UNICODE_ENVIRONMENT,
                      vars.data(),p.root.c_str(),&si,&pi),L"启动 HPCL 失败，请检查 Java 17+");
    PostMessageW(window,WM_APP+1,4,0);
    Handle process(pi.hProcess),thread(pi.hThread);
    for(;;){
        DWORD wait=WaitForSingleObject(process,250);
        if(wait==WAIT_OBJECT_0)break;
        if(wait!=WAIT_TIMEOUT)fail(L"无法获取启动器退出状态");
        if(WaitForSingleObject(cancel,0)==WAIT_OBJECT_0)return;
    }
    DWORD status=0;
    if(GetExitCodeProcess(process,&status)&&status)fail(L"HPCL 异常退出，请检查 JavaFX、系统兼容性和日志",status);
}
