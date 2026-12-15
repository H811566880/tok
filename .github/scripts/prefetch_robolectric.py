#!/usr/bin/env python3
# Fixed official dependency checksums; no dependency/version/test/repository configuration changes.
import hashlib,json,os,pathlib,sys,time,urllib.error,urllib.parse,urllib.request,uuid
ORIGINS=("https://repo.maven.apache.org/maven2/","https://repo1.maven.org/maven2/")
RETRIES=(0,15,30,60,120,180,240,300)
MAX_TOTAL_SECONDS=900
PINS=[{'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '9-robolectric-4913185-2-i7', 'extension': 'jar', 'path': 'org/robolectric/android-all-instrumented/9-robolectric-4913185-2-i7/android-all-instrumented-9-robolectric-4913185-2-i7.jar', 'sha512': '24687b9ea919eb20f5e27e47274f2aa711e98eb332d4769d34044a3b4952a71393831d0a3f61ba726dc8fe220673a76138c11a0716f304999e5b029146fe88eb', 'sha1': '62774277200aae1785bba84232aec389dc7a0953'}, {'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '9-robolectric-4913185-2-i7', 'extension': 'pom', 'path': 'org/robolectric/android-all-instrumented/9-robolectric-4913185-2-i7/android-all-instrumented-9-robolectric-4913185-2-i7.pom', 'sha512': '0c0048dd6cb9dc1fc81038ae9ef77383c842941e17ca5e961d0f9d3f0dda91c2ce31ca8ca11634e613927dbcc75259e39ed5e39ad5406a0ed4316576e0dc7a77', 'sha1': '805a68f425f92d0147bebb9555736d4ebe2c6080'}, {'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '10-robolectric-5803371-i7', 'extension': 'jar', 'path': 'org/robolectric/android-all-instrumented/10-robolectric-5803371-i7/android-all-instrumented-10-robolectric-5803371-i7.jar', 'sha512': 'd8907eec0646ae1b71ec306cc61449c76c61a7a08eaca44eb4aa30937cfcf5dcaf7d0938cbea76b3bd85a83646b012ff499faa11cea45e32df7aff62e791951f', 'sha1': '51e39f5c9fea70739fa7a145e9d02cf8856f380a'}, {'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '10-robolectric-5803371-i7', 'extension': 'pom', 'path': 'org/robolectric/android-all-instrumented/10-robolectric-5803371-i7/android-all-instrumented-10-robolectric-5803371-i7.pom', 'sha512': 'fbb699a6687ff884eb29a200529d237cfa2e7bfabf80f75699d396fccb4017dc2555739b829d2925d5a5b8ea4b0a6a041ab95406ba3e6b39f01c905edc7b7c8d', 'sha1': '8d3b567150ae30521788332b68bc16b391760c55'}, {'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '11-robolectric-6757853-i7', 'extension': 'jar', 'path': 'org/robolectric/android-all-instrumented/11-robolectric-6757853-i7/android-all-instrumented-11-robolectric-6757853-i7.jar', 'sha512': '686c3d5faf7772795fc28f356baf9a92dcd89dedc2f7a16720ce4eb8d7b5ee5932500c623c3028355cc13a14c855210bcba796180681a01b0a7f2a276eb5303d', 'sha1': '2685e41b383ac4d64b0554d7d047806957ff5ac6'}, {'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '11-robolectric-6757853-i7', 'extension': 'pom', 'path': 'org/robolectric/android-all-instrumented/11-robolectric-6757853-i7/android-all-instrumented-11-robolectric-6757853-i7.pom', 'sha512': 'a507fc0fee96fc28e37fc4bdd3140c8d8afcdc8cf562baa5f2879222b0c8ae06862274d0b62a41ed2c8b26095ba392e7c29e3f2e4964093a40fd6bd5fec21075', 'sha1': 'd58693bd7d7629a44ce6a9038677cd74907d67a7'}, {'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '15-robolectric-13954326-i7', 'extension': 'jar', 'path': 'org/robolectric/android-all-instrumented/15-robolectric-13954326-i7/android-all-instrumented-15-robolectric-13954326-i7.jar', 'sha512': '5fc64ffccf4788154162686b3966ddd63abea8326542c465e2a7f0129fc92770d0e1e8ddcfabd7f1500e491ec02e3b4104b9e51b61fccd9cf08006c9dc02987c', 'sha1': 'd684f4e55d30465793a4a9e783f50266097b84df'}, {'group': 'org.robolectric', 'artifact': 'android-all-instrumented', 'version': '15-robolectric-13954326-i7', 'extension': 'pom', 'path': 'org/robolectric/android-all-instrumented/15-robolectric-13954326-i7/android-all-instrumented-15-robolectric-13954326-i7.pom', 'sha512': 'e16eb42ba12b823ede906bec317f73688c58d05ebc7f6f4c39ff555c08926515aac59dbddddd888b87c85a022d756d6aa1520cc0276e2adee2caf946ad79e659', 'sha1': 'a368858be683431361bc5b2b1eaf16b2dc5e3fe2'}, {'group': 'org.robolectric', 'artifact': 'nativeruntime-dist-compat', 'version': '1.0.19', 'extension': 'jar', 'path': 'org/robolectric/nativeruntime-dist-compat/1.0.19/nativeruntime-dist-compat-1.0.19.jar', 'sha512': '72e49291888ccccbfb1321f5d116a9b636064aa3c84ed3e4f57e648156c43e83d53ec8331c0bcc5dca579a44bd1b5963116c5ee08752c048ceb673d0430b229d', 'sha1': '1f6befcda5c961e02c19419b61ea94260e896615'}, {'group': 'org.robolectric', 'artifact': 'nativeruntime-dist-compat', 'version': '1.0.19', 'extension': 'pom', 'path': 'org/robolectric/nativeruntime-dist-compat/1.0.19/nativeruntime-dist-compat-1.0.19.pom', 'sha512': '4cc720caab0c9adcbd63dac9b8cb584504269a3801336f1e03e7d3b0c2a3f0693fe80c47f893a67bfb9fa1d736bcfbae3a2e74129b67ee89134839940148159e', 'sha1': '7cf210fd6cf287c66ad0a78528777cc5815bc166'}]
def digests(path):
    a=hashlib.sha512();b=hashlib.sha1()
    with path.open("rb") as f:
        for block in iter(lambda:f.read(1024*1024),b""):a.update(block);b.update(block)
    return a.hexdigest(),b.hexdigest()
def valid(path,pin):
    return path.is_file() and not path.is_symlink() and digests(path)==(pin["sha512"],pin["sha1"])
def fetch(pin,target,*,opener=urllib.request.urlopen,wait=time.sleep,clock=time.monotonic,deadline=None,origins=ORIGINS):
    # Verified cache hits do not make network requests; corrupt cache is never trusted.
    if valid(target,pin):return "verified-cache"
    target.parent.mkdir(parents=True,exist_ok=True)
    last=None
    for attempt,pause in enumerate(RETRIES):
        if deadline is not None and clock()>=deadline:raise TimeoutError("dependency deadline reached")
        if pause:wait(pause)
        origin=origins[attempt%len(origins)];url=origin+pin["path"]
        tmp=target.with_name(target.name+".part-"+uuid.uuid4().hex)
        try:
            request=urllib.request.Request(url,headers={"User-Agent":"Toki-build-dependency-prefetch/1","Accept-Encoding":"identity"})
            a=hashlib.sha512();b=hashlib.sha1();size=0
            with opener(request,timeout=45) as response,tmp.open("xb") as f:
                final=urllib.parse.urlparse(response.geturl());allowed={urllib.parse.urlparse(x).netloc for x in origins}
                if final.scheme!="https" or final.netloc not in allowed:raise ValueError("unapproved dependency redirect")
                while True:
                    if deadline is not None and clock()>=deadline:raise TimeoutError("dependency deadline reached")
                    block=response.read(1024*1024)
                    if not block:break
                    size+=len(block)
                    if size>(512*1024*1024 if pin["extension"]=="jar" else 1024*1024):raise ValueError("dependency size cap exceeded")
                    a.update(block);b.update(block);f.write(block)
                f.flush();os.fsync(f.fileno())
            if (a.hexdigest(),b.hexdigest())!=(pin["sha512"],pin["sha1"]):raise ValueError("dependency checksum mismatch")
            os.replace(tmp,target)
            return "verified-download"
        except urllib.error.HTTPError as error:
            last=error
            if error.code not in (408,429,500,502,503,504):raise
        except (OSError,TimeoutError) as error:last=error
        finally:
            if tmp.exists():tmp.unlink()
    raise RuntimeError("official dependency download exhausted bounded retries") from last
def main():
    home=pathlib.Path.home();gradle=pathlib.Path(os.environ.get("GRADLE_USER_HOME",str(home/".gradle")))
    repo=home/".m2"/"repository";deadline=time.monotonic()+MAX_TOTAL_SECONDS
    for pin in PINS:
        print("PREFETCH_FETCH "+pin["artifact"]+":"+pin["version"]+"."+pin["extension"],flush=True)
        # Robolectric4.17 MavenArtifactFetcher looks here; all cache hits are SHA512+SHA1 checked.
        if pin["artifact"]=="android-all-instrumented":target=repo/pin["path"]
        else:
            # Gradle's external-module file store is content-addressed by the artifact SHA1.
            target=gradle/"caches"/"modules-2"/"files-2.1"/pin["group"]/pin["artifact"]/pin["version"]/pin["sha1"]/pathlib.PurePosixPath(pin["path"]).name
        mode=fetch(pin,target,deadline=deadline)
        if pin["artifact"]=="android-all-instrumented":
            side=target.with_name(target.name+".sha512");part=side.with_name(side.name+".part")
            part.write_text(pin["sha512"]);os.replace(part,side)
        print("PREFETCH_VERIFIED "+pin["artifact"]+":"+pin["version"]+"."+pin["extension"]+" sha512="+pin["sha512"]+" mode="+mode,flush=True)
    print("PREFETCH_OK files="+str(len(PINS))+" all-fixed-official-checksums",flush=True)
if __name__=="__main__":main()
