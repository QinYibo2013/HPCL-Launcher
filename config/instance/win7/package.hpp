// SPDX-License-Identifier: GPL-3.0-or-later
#pragma once
#include <windows.h>
#include <wincrypt.h>
#include <shlobj.h>
#include <commctrl.h>
#include <commdlg.h>
#include <string>
#include <algorithm>
#include <memory>
#include <set>
#include <array>
#include <vector>
#include <cstdint>
#include <cwctype>
#include <utility>

using S = std::wstring;
using Bytes = std::vector<BYTE>;
using Hash = std::array<BYTE,32>;
using U64 = uint64_t;
using std::to_wstring;

struct Failure { S message; DWORD code; };
[[noreturn]] inline void fail(S s,DWORD code=ERROR_INVALID_DATA) { throw Failure{std::move(s),code}; }
struct Handle {
    HANDLE h;
    explicit Handle(HANDLE x=nullptr):h(x){}
    Handle(const Handle&)=delete;
    Handle& operator=(const Handle&)=delete;
    ~Handle(){ close(); }
    void close(){if(h && h!=INVALID_HANDLE_VALUE) CloseHandle(h);h=nullptr;}
    operator HANDLE() const {return h;}
};
inline void ok(BOOL result,const wchar_t* msg) {if(!result) fail(msg,GetLastError());}
inline S lower(S s){CharLowerBuffW(s.data(),DWORD(s.size()));return s;}
inline S parent(const S& s){return s.substr(0,s.find_last_of(L'\\'));}
inline S hex(const Hash& h){
    S s;
    for(auto b:h){s+=L"0123456789abcdef"[b>>4];s+=L"0123456789abcdef"[b&15];}
    return s;
}
struct Sha {
    HCRYPTPROV provider=0;
    HCRYPTHASH hash=0;
    Sha(){
        ok(CryptAcquireContextW(&provider,nullptr,nullptr,PROV_RSA_AES,CRYPT_VERIFYCONTEXT),L"无法加载校验服务");
        if(!CryptCreateHash(provider,CALG_SHA_256,0,0,&hash)){
            CryptReleaseContext(provider,0);fail(L"无法使用 SHA-256");
        }
    }
    ~Sha(){CryptDestroyHash(hash);CryptReleaseContext(provider,0);}
    void feed(const BYTE* p,DWORD n){ok(CryptHashData(hash,p,n,0),L"校验失败");}
    Hash finish(){Hash h{};DWORD n=32;ok(CryptGetHashParam(hash,HP_HASHVAL,h.data(),&n,0),L"校验失败");return h;}
};
inline U64 length(HANDLE file){
    LARGE_INTEGER n{};
    ok(GetFileSizeEx(file,&n),L"无法获取文件大小");
    return n.QuadPart;
}
inline void seek(HANDLE file,U64 n){
    LARGE_INTEGER pos{};pos.QuadPart=n;
    ok(SetFilePointerEx(file,pos,nullptr,FILE_BEGIN),L"定位文件失败");
}
inline void readAll(HANDLE file,BYTE* p,DWORD n){
    DWORD r=0;ok(ReadFile(file,p,n,&r,nullptr),L"读取失败");
    if(r!=n)fail(L"文件不完整，请重新复制安装包");
}
inline void writeAll(HANDLE file,const BYTE* p,DWORD n){
    DWORD r=0;ok(WriteFile(file,p,n,&r,nullptr),L"写入失败，请检查磁盘空间和权限");
    if(r!=n)fail(L"写入不完整",ERROR_DISK_FULL);
}
inline HANDLE openFile(const S& p,DWORD mode=OPEN_EXISTING){
    HANDLE f=CreateFileW(p.c_str(),mode==OPEN_EXISTING?GENERIC_READ:GENERIC_WRITE,
        mode==OPEN_EXISTING?FILE_SHARE_READ:0,nullptr,mode,
        FILE_ATTRIBUTE_NORMAL|FILE_FLAG_OPEN_REPARSE_POINT,nullptr);
    if(f==INVALID_HANDLE_VALUE)fail(L"无法访问文件，请检查权限或关闭其他实例",GetLastError());
    BY_HANDLE_FILE_INFORMATION i{};
    if(!GetFileInformationByHandle(f,&i)||(i.dwFileAttributes&(FILE_ATTRIBUTE_DIRECTORY|FILE_ATTRIBUTE_REPARSE_POINT))){
        CloseHandle(f);fail(L"文件类型异常");
    }
    return f;
}
inline void directory(const S& p,bool create=true){
    if(p.size()>=MAX_PATH-12)fail(L"缓存路径过长，请使用较短的目录",ERROR_FILENAME_EXCED_RANGE);
    if(create&&!CreateDirectoryW(p.c_str(),nullptr)&&GetLastError()!=ERROR_ALREADY_EXISTS)
        fail(L"无法创建缓存目录，请检查权限",GetLastError());
    DWORD a=GetFileAttributesW(p.c_str());
    if(a==INVALID_FILE_ATTRIBUTES||!(a&FILE_ATTRIBUTE_DIRECTORY)||(a&FILE_ATTRIBUTE_REPARSE_POINT))
        fail(L"目录缺失或为链接。请完整解压存档包，并检查缓存路径");
}
struct Cursor {
    const Bytes& data; size_t pos=0;
    const BYTE* take(size_t n){
        if(n>data.size()-pos) fail(L"清单不完整");
        const BYTE* ptr=data.data()+pos;pos+=n;return ptr;
    }
    U64 number(int count=4){
        U64 n=0;const BYTE* p=take(count);
        for(int i=0;i<count;i++) n=n*256+p[i];
        return n;
    }
    Hash digest(){Hash h{};memcpy(h.data(),take(32),32);return h;}
    S text(){
        auto n=number();
        if(!n||n>4096)fail(L"清单字段长度异常");
        auto p=reinterpret_cast<const char*>(take(n));
        S s(n,0);int m=MultiByteToWideChar(CP_UTF8,MB_ERR_INVALID_CHARS,p,int(n),s.data(),int(n));
        if(!m) fail(L"清单编码错误");
        s.resize(m);
        for(auto c:s)if(c<32)fail(L"清单含控制字符");
        return s;
    }
};
inline void safePath(const S& path){
    if(path==L"client.jar"||path==L"icon.png")return;
    if((path.rfind(L"runtime/",0)!=0&&path.rfind(L"libraries/",0)!=0&&path.rfind(L"assets/",0)!=0&&path.rfind(L"natives/",0)!=0&&path.rfind(L"game/",0)!=0)||path.find_first_of(L"\\:*?\"<>|")!=S::npos)fail(L"非法文件路径");
    size_t begin=0;
    for(;;){
        size_t end=path.find(L'/',begin);S part=path.substr(begin,end-begin);
        if(part.empty()||part.back()==L'.'||part.back()==L' ')fail(L"非法路径分段");
        S dev=lower(part.substr(0,part.find(L'.')));
        if(dev.empty()||dev.back()==L' '||dev==L"con"||dev==L"prn"||dev==L"aux"||dev==L"nul"||
           dev==L"conin$"||dev==L"conout$"||(dev.size()==4&&(dev.substr(0,3)==L"com"||dev.substr(0,3)==L"lpt")&&
           wcschr(L"0123456789¹²³",dev[3])))fail(L"保留设备路径");
        if(end==S::npos)break;
        begin=end+1;
    }
}
struct Entry { S name; U64 offset,size; Hash digest; };
struct Package {
    S exe,title,game,loader,root,policy,jvmArgs,gameArgs;
    S mainClass,version,assetIndex,releaseType,launcherVersion;
    std::vector<S> jvm,arguments,classpath;
    std::vector<S> tuning[6];
    S gameDir() const {return portable?parent(exe)+L"\\.minecraft":root+L"\\game";}
    S location(const S& name) const {
        return name.rfind(L"game\\",0)==0?gameDir()+L"\\"+name.substr(5):root+L"\\"+name;
    }
    bool portable=false;
    int minimum=0,maximum=255;
    S javaRequirement() const {
        return minimum==maximum ? L"Java "+std::to_wstring(minimum) : L"Java ≥ "+std::to_wstring(minimum);
    }
    std::vector<Entry> entries;
    Handle file;
    Package(const S& path):exe(path),file(openFile(path)){
        U64 end=length(file);
        if(end<48)fail(L"文件不完整");
        Bytes trailer(48);seek(file,end-48);readAll(file,trailer.data(),48);
        Cursor footer{trailer};auto expected=footer.digest();auto bytes=footer.number(8);
        if(memcmp(footer.take(8),"HPCLD03!",8)||bytes>16*1024*1024||bytes>end-48)fail(L"无法识别实例清单");
        U64 start=end-48-bytes;
        Bytes table(bytes);seek(file,start);readAll(file,table.data(),DWORD(bytes));
        Sha hash;hash.feed(table.data(),DWORD(bytes));
        if(hash.finish()!=expected)fail(L"安装包清单损坏");
        Cursor c{table};title=c.text();game=c.text();loader=c.text();policy=c.text();
        mainClass=c.text();version=c.text();assetIndex=c.text();releaseType=c.text();launcherVersion=c.text();
        if(mainClass.find_first_not_of(L"ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_.$")!=S::npos||
           mainClass.rfind(L"org.jackhuang.hmcl.",0)==0||mainClass.rfind(L"javafx.",0)==0)
            fail(L"游戏主类无效");
        auto strings=[&](std::vector<S>& values){
            U64 count=c.number();if(count>8192)fail(L"启动参数过多");
            while(count--)values.push_back(c.text());
        };
        strings(jvm);strings(arguments);strings(classpath);
        for(auto& flags:tuning)strings(flags);
        for(auto& item:classpath){
            safePath(item);
            if((item!=L"client.jar"&&item.rfind(L"libraries/",0)!=0)||item.find(L';')!=S::npos)fail(L"类路径无效");
        }
        auto flag=c.number();if(flag>1)fail(L"存档标志无效");
        portable=flag==1;minimum=int(c.number());maximum=int(c.number());
        U64 count=c.number(),offset=c.number(8);
        if(count>120000||count<2||offset<1024||offset>start||minimum<1||minimum>maximum||maximum>255||
            (policy!=L"local"&&policy!=L"ask"&&policy!=L"bundled"))fail(L"安装包参数异常");
        std::set<S> names;
        for(U64 i=0;i<count;i++){
            S name=c.text();safePath(name);
            U64 n=c.number(8);
            if((name==L"client.jar")&&!n)fail(L"游戏核心为空");
            if(!names.insert(lower(name)).second||n>start-offset||(name==L"icon.png"&&n>1024*1024))
                fail(L"文件列表异常");
            std::replace(name.begin(),name.end(),L'/',L'\\');
            entries.push_back({name,offset,n,c.digest()});offset+=n;
        }
        if(c.pos!=bytes||offset!=start||!names.count(L"client.jar")||classpath.empty())fail(L"缺少必要文件");
        for(auto& item:classpath)if(!names.count(lower(item)))fail(L"缺少游戏依赖："+item);
        wchar_t local[MAX_PATH]{};
        if(FAILED(SHGetFolderPathW(nullptr,CSIDL_LOCAL_APPDATA|CSIDL_FLAG_CREATE,nullptr,SHGFP_TYPE_CURRENT,local)))
            fail(L"不能打开本地应用数据目录");
        root=S(local)+L"\\HPCL";directory(root);root+=L"\\Direct2";directory(root);
        root+=L"\\"+hex(expected).substr(0,32);directory(root);
    }
};
inline void cancelled(HANDLE cancel){if(WaitForSingleObject(cancel,0)==WAIT_OBJECT_0)fail(L"已取消",ERROR_CANCELLED);}
template<class Progress> void prepare(Package& p,HANDLE cancel,bool runtimeOnly,Progress progress){
    Handle lock(CreateFileW((p.root+L"\\.lock").c_str(),GENERIC_WRITE,0,nullptr,OPEN_ALWAYS,
                           FILE_FLAG_OPEN_REPARSE_POINT|FILE_FLAG_DELETE_ON_CLOSE,nullptr));
    if(lock.h==INVALID_HANDLE_VALUE)fail(L"此实例正在释放，或缓存不可写",GetLastError());
    if(!runtimeOnly)directory(p.gameDir(),!p.portable);
    U64 needed=0,total=0,done=0;
    for(auto& e:p.entries){
        if((e.name.rfind(L"runtime\\",0)==0)!=runtimeOnly)continue;
        S name=p.location(e.name);
        if(!runtimeOnly&&e.name.rfind(L"game\\",0)==0) {
            if(e.name.rfind(L"game\\mods\\",0)!=0 && e.name.rfind(L"game\\config\\",0)!=0 &&
               e.name.rfind(L"game\\resourcepacks\\",0)!=0 && e.name.rfind(L"game\\shaderpacks\\",0)!=0 &&
               e.name.rfind(L"game\\screenshots\\",0)!=0 && e.name!=L"game\\options.txt" && e.name!=L"game\\servers.dat")
                fail(L"无效的游戏文件");
        }
        if(name.size()+8>=MAX_PATH)fail(L"Java 文件路径过长，请缩短目录");
        for(auto i=name.find(L'\\',(e.name.rfind(L"game\\",0)==0?p.gameDir():p.root).size()+1);i!=S::npos;i=name.find(L'\\',i+1))directory(name.substr(0,i));
        DWORD a=GetFileAttributesW(name.c_str());
        if(a==INVALID_FILE_ATTRIBUTES)needed+=e.size+4096;
        else if(a&(FILE_ATTRIBUTE_DIRECTORY|FILE_ATTRIBUTE_REPARSE_POINT))fail(L"缓存路径不安全");
        total+=e.size;
    }
    ULARGE_INTEGER free{};
    ok(GetDiskFreeSpaceExW(p.root.c_str(),&free,nullptr,nullptr),L"读取磁盘信息失败");
    if(needed>free.QuadPart)fail(L"磁盘空间不足，请清理系统盘",ERROR_DISK_FULL);
    Bytes block(256*1024);
    int last=-1;
    for(auto& e:p.entries){
        if((e.name.rfind(L"runtime\\",0)==0)!=runtimeOnly)continue;
        cancelled(cancel);
        S dest=p.location(e.name);
        bool cached=GetFileAttributesW(dest.c_str())!=INVALID_FILE_ATTRIBUTES;
        if(cached&&(e.name==L"game\\options.txt"||e.name==L"game\\servers.dat"||e.name.rfind(L"game\\config\\",0)==0)){done+=e.size;continue;}
        S temp=parent(dest)+L"\\.extract-"+to_wstring(e.offset)+L".part";
        if(temp.size()>=MAX_PATH)fail(L"恢复目录路径过长");
        if(!cached && GetFileAttributesW(temp.c_str())!=INVALID_FILE_ATTRIBUTES)
            ok(DeleteFileW(temp.c_str()),L"无法清理中断的临时文件");
        Handle f(openFile(cached?dest:temp,cached?OPEN_EXISTING:CREATE_NEW));
        if(cached&&length(f)!=e.size)fail(L"缓存大小异常，请备份后移走损坏的缓存文件");
        if(!cached)seek(p.file,e.offset);
        Sha sha;
        try{
            for(U64 left=e.size;left;){
                cancelled(cancel);DWORD n=DWORD(std::min<U64>(block.size(),left));
                readAll(cached?f.h:p.file.h,block.data(),n);sha.feed(block.data(),n);
                if(!cached)writeAll(f,block.data(),n);
                left-=n;done+=n;
                int pct=int(100.0*done/total);
                if(pct!=last){progress(cached,pct);last=pct;}
            }
            if(sha.finish()!=e.digest)fail(L"文件校验失败，请检查安装包和缓存");
            if(!cached){
                ok(FlushFileBuffers(f),L"缓存写入失败");f.close();
                ok(MoveFileExW(temp.c_str(),dest.c_str(),MOVEFILE_WRITE_THROUGH),L"无法提交文件，未覆盖原文件");
            }
        }catch(...){f.close();if(!cached)DeleteFileW(temp.c_str());throw;}
    }
}
