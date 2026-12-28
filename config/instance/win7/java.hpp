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
    bool hotspot=false;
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
    auto leaf=lower(r.exe.substr(r.exe.find_last_of(L'\\')+1));
    if(!regular(r.exe)||(leaf!=L"java.exe"&&leaf!=L"javaw.exe"))return false;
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
    auto vm=property(data,"java.vm.name");
    r.hotspot=vm.find("HotSpot")!=std::string::npos||vm.find("OpenJDK 64-Bit Server VM")!=std::string::npos;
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
        auto leaf=lower(path.substr(path.find_last_of(L'\\')+1));
        if(leaf!=L"java.exe"&&leaf!=L"javaw.exe")path+=L"\\bin\\java.exe";
        if(path.size()>=MAX_PATH)return;
        if(regular(path)&&seen.insert(lower(path)).second)list.push_back({path,L"",L"",L"",where,0});
    };
    auto bundled=[&](){
        for(auto& e:p.entries)if(lower(e.name)==L"runtime\\bin\\java.exe")add(p.root+L"\\"+e.name,L"包内");
    };
    if(policy==L"manual"){add(manual,L"手选");return list;}
    if(policy==L"bundled"){bundled();return list;}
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
    // Search known JDK/JRE caches only, never probe arbitrary files from game directories.
    auto scan=[&](auto&& self,const S& dir,int depth)->void {
        if(dir.empty()||dir.size()>MAX_PATH-20||list.size()>=96)return;
        DWORD attr=GetFileAttributesW(dir.c_str());
        if(attr==INVALID_FILE_ATTRIBUTES||(attr&FILE_ATTRIBUTE_REPARSE_POINT)||!(attr&FILE_ATTRIBUTE_DIRECTORY))return;
        add(dir);
        if(!depth)return;
        WIN32_FIND_DATAW data{};
        HANDLE h=FindFirstFileW((dir+L"\\*").c_str(),&data);
        if(h==INVALID_HANDLE_VALUE)return;
        int limit=96;
        do{
            if(data.cFileName[0]!=L'.'&&(data.dwFileAttributes&FILE_ATTRIBUTE_DIRECTORY))
                self(self,dir+L"\\"+data.cFileName,depth-1);
        }while(--limit&&list.size()<96&&FindNextFileW(h,&data));
        FindClose(h);
    };
    for(auto dir:{env(L"USERPROFILE")+L"\\.jdks",env(L"USERPROFILE")+L"\\.gradle\\jdks",
                  env(L"LOCALAPPDATA")+L"\\Programs\\Eclipse Adoptium",env(L"APPDATA")+L"\\.minecraft\\runtime",
                  env(L"LOCALAPPDATA")+L"\\Packages\\Microsoft.4297127D64EC6_8wekyb3d8bbwe\\LocalCache\\Local\\runtime",
                  env(L"APPDATA")+L"\\.hmcl\\java",env(L"APPDATA")+L"\\.hpcl\\java",
                  env(L"USERPROFILE")+L"\\.hpcl\\java",env(L"LOCALAPPDATA")+L"\\HPCL\\java"})
        if(dir.size()>3&&dir[1]==L':')scan(scan,dir,3);
    return list;
}

// Java UUID.nameUUIDFromBytes("OfflinePlayer:" + ASCII username).
inline S offlineId(const S& user){
    HCRYPTPROV provider=0; HCRYPTHASH hash=0;
    ok(CryptAcquireContextW(&provider,nullptr,nullptr,PROV_RSA_AES,CRYPT_VERIFYCONTEXT),L"无法生成本地 UUID");
    std::string input="OfflinePlayer:"+std::string(user.begin(),user.end());
    Hash bytes{};DWORD len=16;
    BOOL success=CryptCreateHash(provider,CALG_MD5,0,0,&hash)&&
        CryptHashData(hash,reinterpret_cast<const BYTE*>(input.data()),DWORD(input.size()),0)&&
        CryptGetHashParam(hash,HP_HASHVAL,bytes.data(),&len,0);
    if(hash)CryptDestroyHash(hash);
    CryptReleaseContext(provider,0);
    if(!success||len!=16)fail(L"系统策略不允许生成本地 UUID");
    bytes[6]=(bytes[6]&15)|48;bytes[8]=(bytes[8]&63)|128;
    return hex(bytes).substr(0,32);
}
inline S shortName(const S& path){
    wchar_t buf[MAX_PATH]{};
    DWORD n=GetShortPathNameW(path.c_str(),buf,MAX_PATH);
    return n&&n<MAX_PATH?S(buf):path;
}
inline S expand(const S& arg,const std::map<S,S>& vars){
    S result;size_t start=0;
    for(;;){
        auto i=arg.find(L"${",start);
        if(i==S::npos)return result+arg.substr(start);
        result+=arg.substr(start,i-start);
        auto end=arg.find(L'}',i+2);
        if(end==S::npos)fail(L"参数占位符损坏");
        S key=arg.substr(i+2,end-i-2);
        auto found=vars.find(key);
        if(found==vars.end())fail(L"不支持的游戏参数："+key);
        result+=found->second;start=end+1;
    }
}
// Java 9+ supports one quoted, escaped argument per line in a launcher argument file.
inline void argumentFile(const S& path,const std::vector<S>& args){
    S data;
    for(auto& s:args){
        data+=L'"';
        for(auto ch:s){if(ch==L'\\'||ch==L'"')data+=L'\\';data+=ch;}
        data+=L"\"\r\n";
    }
    BOOL lost=FALSE;BOOL* check=GetACP()==CP_UTF8?nullptr:&lost;
    int count=WideCharToMultiByte(CP_ACP,0,data.data(),int(data.size()),nullptr,0,nullptr,check);
    if(count<=0||lost)fail(L"参数无法编码，请缩短目录或使用系统支持的路径");
    Bytes bytes(count);
    if(!WideCharToMultiByte(CP_ACP,0,data.data(),int(data.size()),(char*)bytes.data(),count,nullptr,check)||lost)
        fail(L"无法编码启动参数");
    Handle file(openFile(path,CREATE_NEW));writeAll(file,bytes.data(),DWORD(bytes.size()));
}
inline void runGame(const Package& p,const Runtime& game,const S& user,HANDLE cancel,HWND w){
    directory(p.root+L"\\natives");
    S root=shortName(p.root),work=p.gameDir(),cp;
    if(root.find(L';')!=S::npos)fail(L"游戏路径不能包含分号");
    for(auto& path:p.classpath){
        if(!cp.empty())cp+=L';';
        S relative=path;
        std::replace(relative.begin(),relative.end(),L'/',L'\\');
        cp+=root+L"\\"+relative;
    }
    S id=offlineId(user),client=root+L"\\client.jar",libs=root+L"\\libraries";
    wchar_t language[LOCALE_NAME_MAX_LENGTH]={};
    if(!GetUserDefaultLocaleName(language,LOCALE_NAME_MAX_LENGTH))lstrcpynW(language,L"en-US",LOCALE_NAME_MAX_LENGTH);
    std::map<S,S> vars={
        {L"file_separator",L"\\"},{L"language",language},
        {L"auth_player_name",user},{L"auth_uuid",id},{L"auth_access_token",L"0"},{L"auth_session",L"0"},
        {L"user_type",L"legacy"},{L"user_properties",L"{}"},{L"profile_properties",L"{}"},
        {L"clientid",L""},{L"client_id",L""},{L"auth_xuid",L""},{L"xuid",L""},
        {L"version_name",p.version},{L"version_type",p.releaseType},{L"profile_name",p.version},
        {L"game_directory",shortName(work)},{L"assets_root",root+L"\\assets"},{L"game_assets",root+L"\\assets"},
        {L"assets_index_name",p.assetIndex},{L"natives_directory",root+L"\\natives"},
        {L"library_directory",libs},{L"libraries_directory",libs},{L"classpath_separator",L";"},
        {L"classpath",cp},{L"primary_jar",client},{L"primary_jar_name",L"client.jar"},
        {L"launcher_name",L"HPCL"},{L"launcher_version",p.launcherVersion},
        {L"resolution_width",L"854"},{L"resolution_height",L"480"}};
    std::vector<S> args;
    for(auto& arg:p.jvm)args.push_back(expand(arg,vars));
    if(game.hotspot) {
        MEMORYSTATUSEX memory{}; memory.dwLength=sizeof(memory);
        bool large=GlobalMemoryStatusEx(&memory)&&memory.ullTotalPhys>4ULL*1024*1024*1024;
        int profile=game.major==8?0:((game.major==25||game.major==26)?4:2);
        const auto& flags=p.tuning[profile+(large?1:0)];
        args.insert(args.end(),flags.begin(),flags.end());
        // Conservative x64 setting for affected release lines, including patched builds.
        if(game.major>=17&&game.major<=27)args.push_back(L"-XX:-UseBASE64Intrinsics");
    }
    if(game.major==16)args.push_back(L"--illegal-access=permit");
    if(game.major==24||game.major==25)args.push_back(L"--sun-misc-unsafe-memory-access=allow");
    args.push_back(p.mainClass);
    for(auto& arg:p.arguments)args.push_back(expand(arg,vars));
    if(p.mainClass.empty() || p.mainClass.rfind(L"org.jackhuang.hmcl.",0)==0 || p.mainClass.rfind(L"javafx.",0)==0)
        fail(L"游戏主类无效，请重新导出");
    S cmd=quote(game.exe);
    for(auto& arg:args)cmd+=L" "+quote(arg);
    cancelled(cancel);
    S file;
    if(cmd.size()>=32760){
        if(game.major<9)fail(L"Java 8 命令行过长，请缩短游戏路径或减少依赖");
        file=p.root+L"\\args-"+to_wstring(GetCurrentProcessId())+L"-"+to_wstring(GetTickCount64())+L".txt";
        argumentFile(file,args);
        cmd=quote(game.exe)+L" "+quote(L"@"+file);
    }
    STARTUPINFOW si{};si.cb=sizeof si;PROCESS_INFORMATION pi{};
    BOOL started=CreateProcessW(game.exe.c_str(),cmd.data(),nullptr,nullptr,FALSE,CREATE_NO_WINDOW,
                                nullptr,work.c_str(),&si,&pi);
    DWORD err=GetLastError();
    if(!started){if(!file.empty())DeleteFileW(file.c_str());fail(L"无法创建 Minecraft 进程，请检查 Java 与路径",err);}
    Handle process(pi.hProcess),thread(pi.hThread);
    PostMessageW(w,WM_APP+1,4,0);
    DWORD status=1;
    if(WaitForSingleObject(process,INFINITE)==WAIT_OBJECT_0)GetExitCodeProcess(process,&status);
    if(!file.empty())DeleteFileW(file.c_str());
    if(status)fail(L"Minecraft 异常退出，请检查 Java、加载器与游戏日志："+work+L"\\logs\\latest.log",status);
}
