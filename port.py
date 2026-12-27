from pathlib import Path
import subprocess as sp, re, os
u="b81196481bdbc4d1efe5c7dcb5fe5ab0dc35d6ce"
b="fbcc17472f08e877d60d6b715734e8054e9e61ee"
def git(*args):return sp.check_output(['git',*map(str,args)])
def read(ref,path):return git('show',ref+':'+str(path)).decode()
def sub(path,old,new):
 p=Path(path);s=p.read_text();p.write_text(s.replace(old,new))
def delta(path,base=b):
 return read('HEAD',path)!=read(base,path)
def restore(ref,*paths):git('restore','--source='+ref,'--staged','--worktree','--',*paths)
def merge(path,favor='ours'):
 p=Path(path)
 orig,old,new=(read(r,p) for r in ['HEAD',b,u])
 # Keep HPCL hunks in a conflict; update clean hunks.
 if old==orig: p.write_text(new);return
 for i,src in enumerate([orig,old,new]):Path('/tmp/m'+str(i)).write_text(src)
 out=sp.run(['git','merge-file','-p','--'+favor,'/tmp/m0','/tmp/m1','/tmp/m2'],stdout=sp.PIPE)
 if out.returncode:print('OVERLAP',path)
 p.write_bytes(out.stdout)
H=Path('HMCL/src/main/java/org/jackhuang/hmcl')
C=Path('HMCLCore/src/main/java/org/jackhuang/hmcl')
A=Path('HMCL/src/main/resources/assets')
restore(u,'HMCLCore/src','HMCLBoot/src','minecraft/libraries','gradle/libs.versions.toml')
Path('HMCLCore/build.gradle.kts').write_text(read(u,'HMCLCore/build.gradle.kts').split('tasks.register("updateClientSha1"')[0].replace('    mustRunAfter("updateClientSha1")\n\n','').rstrip()+'\n')
for path in ['auth/OAuth','auth/microsoft/MicrosoftService','auth/microsoft/MicrosoftAccount','auth/yggdrasil/YggdrasilService','task/FetchTask','task/AsyncTaskExecutor']:
 p=C/(path+'.java')
 if p.exists() and sp.call(['git','cat-file','-e','HEAD:'+str(p)],stderr=sp.DEVNULL)==0:merge(p)
for path in git('diff','--name-only',b,'HEAD','--','HMCLCore/src/test').decode().splitlines():
 if not Path(path).exists():restore('HEAD',path)
restore(u,H/'game',H/'java')
for name in ['InstanceJava','LaunchShortcut','OAuthServer','TexturesLoader']:
 p=H/'game'/(name+'.java')
 if p.exists():merge(p)
 else:restore('HEAD',p)
for name in ['GameDirectory','GameDirectoryManager','GameSettings','DownloadProviders','DownloadSource','LegacyGameSettingsMigrator']:
 merge(H/'setting'/(name+'.java'))
restore(u,H/'setting/GameInstanceIconType.java',H/'util/NativePatcher.java')
for name in ['IdentityPropertyKey','RegionUtils','SynchronizedExceptionalLazy','DataURL']:
 p=H/'util'/(name+'.java')
 if sp.call(['git','cat-file','-e',u+':'+str(p)],stderr=sp.DEVNULL)==0:restore(u,p)
for n in ['natives.json','addon/mod.csv','addon/modpack.csv']:
 if sp.call(['git','cat-file','-e',u+':'+str(A/n)],stderr=sp.DEVNULL)==0:restore(u,A/n)

sub(C/'modpack/multimc/MultiMCComponents.java','Base64.getDecoder().decode(', 'org.jackhuang.hmcl.util.Base64Utils.decode(')
restore(u,H/'util/NativePatcher.java')
for p in H.rglob('*.java'):
 if 'game' in p.relative_to(H).parts[:1] or 'java' in p.relative_to(H).parts[:1]:continue
 if 'upgrade' in p.parts:continue
 s=p.read_text()
 if not re.search(r'\b(Version|LibraryAnalyzer|VersionNotFoundException)\b',s):continue
 s=s.replace('org.jackhuang.hmcl.download.LibraryAnalyzer','org.jackhuang.hmcl.game.GameComponentAnalyzer')
 s=s.replace('org.jackhuang.hmcl.game.Version;', 'org.jackhuang.hmcl.game.GameInstanceManifest;')
 s=s.replace('org.jackhuang.hmcl.game.VersionNotFoundException','org.jackhuang.hmcl.game.NoSuchGameInstanceException')
 s=s.replace('LibraryAnalyzer.LibraryType','GameComponentType').replace('LibraryAnalyzer','GameComponentAnalyzer')
 if 'GameComponentType' in s and 'import org.jackhuang.hmcl.game.*;' not in s:
  s=s.replace('import org.jackhuang.hmcl.game.GameComponentAnalyzer;', 'import org.jackhuang.hmcl.game.GameComponentAnalyzer;\nimport org.jackhuang.hmcl.game.GameComponentType;')
 if 'import org.jackhuang.hmcl.game.GameInstanceManifest;' in s or 'import org.jackhuang.hmcl.game.*;' in s:
  s=re.sub(r'\bVersion\b','GameInstanceManifest',s)
  s=s.replace('VersionNotFoundException','NoSuchGameInstanceException')
 p.write_text(s)
