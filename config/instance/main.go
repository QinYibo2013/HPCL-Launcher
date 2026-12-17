// Build with GOOS=windows GOARCH=amd64 CGO_ENABLED=0 go build -trimpath -buildvcs=false -ldflags="-s -w" -o instance-bootstrap.exe main.go.
package main

import (
	"archive/zip"
	"crypto/sha256"
	"debug/pe"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"os/exec"
	"path/filepath"
	"sort"
	"strings"
)

// validName accepts only the fixed payloads and paths below the bundled runtime.
func validName(name string) bool {
	if name == "HPCL.exe" || name == "modpack.mrpack" || name == "java-policy.txt" || name == "portable-world.txt" {
		return true
	}
	if !strings.HasPrefix(name, "runtime/") || !fs.ValidPath(name) || strings.ContainsAny(name, `\:<>"|?*`) {
		return false
	}
	for _, part := range strings.Split(name, "/") {
		device := strings.ToUpper(strings.SplitN(part, ".", 2)[0])
		if device == "CON" || device == "PRN" || device == "AUX" || device == "NUL" ||
			(len(device) == 4 && (strings.HasPrefix(device, "COM") || strings.HasPrefix(device, "LPT")) && device[3] >= '1' && device[3] <= '9') {
			return false
		}
		if strings.HasSuffix(part, ".") || strings.HasSuffix(part, " ") || !filepath.IsLocal(part) {
			return false
		}
		for _, ch := range part {
			if ch < 32 {
				return false
			}
		}
	}
	return true
}

// The exporter appends a ZIP with the launcher, modpack, policy and optional runtime. Each instance gets its own
// writable directory. Existing files must match the package byte for byte.
func prepare(executable, base string) (string, error) {
	archive, err := zip.OpenReader(executable)
	if err != nil {
		return "", err
	}
	defer archive.Close()
	if len(archive.File) < 3 || len(archive.File) > 20000 {
		return "", errors.New("invalid package file count")
	}
	stage, err := os.MkdirTemp(base, ".hpcl-")
	if err != nil {
		return "", err
	}
	defer os.RemoveAll(stage)
	digests := map[string]string{}
	seen := map[string]bool{}
	var total uint64
	for _, f := range archive.File {
		folded := strings.ToLower(f.Name)
		total += f.UncompressedSize64
		if !validName(f.Name) || seen[folded] || total > 4<<30 || !f.Mode().IsRegular() || f.UncompressedSize64 > 2<<30 {
			return "", errors.New("invalid package entry")
		}
		if f.Name == "portable-world.txt" && f.UncompressedSize64 != 1 {
			return "", errors.New("invalid portable world marker")
		}
		if f.Name == "java-policy.txt" && f.UncompressedSize64 > 16 {
			return "", errors.New("invalid Java policy size")
		}
		seen[folded] = true
		if err := os.MkdirAll(filepath.Dir(filepath.Join(stage, f.Name)), 0700); err != nil {
			return "", err
		}
		src, err := f.Open()
		if err != nil {
			return "", err
		}
		dst, err := os.OpenFile(filepath.Join(stage, f.Name), os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0600)
		if err != nil {
			src.Close()
			return "", err
		}
		hash := sha256.New()
		n, err := io.Copy(io.MultiWriter(dst, hash), io.LimitReader(src, int64(f.UncompressedSize64)+1))
		closeErr := dst.Close()
		src.Close()
		if err != nil || closeErr != nil || uint64(n) != f.UncompressedSize64 {
			return "", errors.New("incomplete or damaged package")
		}
		digests[f.Name] = hex.EncodeToString(hash.Sum(nil))
	}
	for _, required := range []string{"HPCL.exe", "modpack.mrpack", "java-policy.txt"} {
		if digests[required] == "" {
			return "", errors.New("missing " + required)
		}
	}
	names := make([]string, 0, len(digests))
	for name := range digests {
		names = append(names, name)
	}
	sort.Strings(names)
	identity := sha256.New()
	for _, name := range names {
		fmt.Fprintf(identity, "%s%c%s", name, 0, digests[name])
	}
	key := identity.Sum(nil)
	target := filepath.Join(base, fmt.Sprintf("HPCL-%x", key[:12]))
	if err := os.Rename(stage, target); err == nil {
		return target, nil
	}
	info, err := os.Lstat(target)
	if err != nil || !info.IsDir() {
		return "", errors.New("instance directory unavailable")
	}
	runtimeDir := filepath.Join(target, "runtime")
	if _, err := os.Lstat(runtimeDir); err == nil {
		if err := filepath.WalkDir(runtimeDir, func(path string, entry fs.DirEntry, err error) error {
			if err != nil {
				return err
			}
			if entry.IsDir() {
				return nil
			}
			rel, err := filepath.Rel(target, path)
			if err != nil || !entry.Type().IsRegular() || digests[filepath.ToSlash(rel)] == "" {
				return errors.New("unexpected runtime entry: " + path)
			}
			return nil
		}); err != nil {
			return "", err
		}
	}
	for name, want := range digests {
		path := filepath.Join(target, name)
		info, err := os.Lstat(path)
		if err != nil || !info.Mode().IsRegular() || info.Size() > 2<<30 {
			return "", errors.New("unexpected existing file: " + name)
		}
		src, err := os.Open(path)
		if err != nil {
			return "", err
		}
		hash := sha256.New()
		_, err = io.Copy(hash, src)
		src.Close()
		if err != nil || hex.EncodeToString(hash.Sum(nil)) != want {
			return "", errors.New("existing file differs: " + path)
		}
	}
	return target, nil
}

// validatePack checks the bounded Modrinth archive before handing it to HPCL's installer.
func validatePack(path string) error {
	pack, err := zip.OpenReader(path)
	if err != nil {
		return err
	}
	defer pack.Close()
	if len(pack.File) > 30000 {
		return errors.New("too many modpack entries")
	}
	seen := map[string]bool{}
	var total uint64
	for _, f := range pack.File {
		name := strings.TrimSuffix(f.Name, "/")
		folded := strings.ToLower(name)
		if seen[folded] || !validName("runtime/"+name) {
			return errors.New("invalid modpack path")
		}
		seen[folded] = true
		if name != "modrinth.index.json" && name != "client-overrides" && !strings.HasPrefix(name, "client-overrides/") {
			return errors.New("unknown modpack entry")
		}
		if f.FileInfo().IsDir() {
			continue
		}
		if !f.Mode().IsRegular() || f.UncompressedSize64 > 2<<30 {
			return errors.New("invalid modpack entry")
		}
		total += f.UncompressedSize64
		if total > 4<<30 {
			return errors.New("modpack too large")
		}
		src, err := f.Open()
		if err != nil {
			return err
		}
		if name == "modrinth.index.json" {
			if f.UncompressedSize64 > 16<<20 {
				src.Close()
				return errors.New("manifest too large")
			}
			var manifest struct {
				Game  string
				Files []struct {
					Path     string
					FileSize int64
				}
			}
			data, readErr := io.ReadAll(io.LimitReader(src, int64(f.UncompressedSize64)+1))
			src.Close()
			if readErr != nil || json.Unmarshal(data, &manifest) != nil || manifest.Game != "minecraft" {
				return errors.New("damaged manifest")
			}
			for _, remote := range manifest.Files {
				if !validName("runtime/"+remote.Path) || remote.FileSize < 0 {
					return errors.New("invalid dependency path")
				}
				total += uint64(remote.FileSize)
				if total > 4<<30 {
					return errors.New("dependencies too large")
				}
			}
		} else {
			n, err := io.Copy(io.Discard, io.LimitReader(src, int64(f.UncompressedSize64)+1))
			src.Close()
			if err != nil || uint64(n) != f.UncompressedSize64 {
				return errors.New("damaged modpack contents")
			}
		}
	}
	if !seen["modrinth.index.json"] {
		return errors.New("missing dependency manifest")
	}
	return nil
}

// portableGameFolder is used only by a package carrying the explicit portable marker.
func portableGameFolder(executable, packageDir string) (string, error) {
	marker, err := os.ReadFile(filepath.Join(packageDir, "portable-world.txt"))
	if os.IsNotExist(err) {
		return "", nil
	}
	if err != nil {
		return "", err
	}
	if string(marker) != "1" {
		return "", errors.New("invalid portable world marker")
	}
	folder := filepath.Join(filepath.Dir(executable), ".minecraft")
	for _, path := range []string{folder, filepath.Join(folder, "saves")} {
		info, err := os.Lstat(path)
		if err != nil || !info.IsDir() || info.Mode()&os.ModeSymlink != 0 {
			return "", errors.New("Extract the whole ZIP. Keep the .minecraft folder next to this EXE.")
		}
	}
	return folder, nil
}

func run() error {
	exe, err := os.Executable()
	if err != nil {
		return err
	}
	base, err := os.UserCacheDir()
	if err != nil {
		return err
	}
	base = filepath.Join(base, "HPCL", "Instances")
	if err = os.MkdirAll(base, 0700); err != nil {
		return err
	}
	dir, err := prepare(exe, base)
	if err != nil {
		return err
	}
	if err := validatePack(filepath.Join(dir, "modpack.mrpack")); err != nil {
		return err
	}
	policy, err := os.ReadFile(filepath.Join(dir, "java-policy.txt"))
	if err != nil {
		return err
	}
	child := exec.Command(filepath.Join(dir, "HPCL.exe"))
	child.Dir = dir
	portableRoot, err := portableGameFolder(exe, dir)
	if err != nil {
		return err
	}
	config := dir
	if portableRoot != "" {
		// Copies extracted to different locations must not share launcher settings.
		id := sha256.Sum256([]byte(portableRoot))
		config = filepath.Join(dir, fmt.Sprintf("portable-%x", id[:12]))
	}
	child.Env = append(os.Environ(), "HPCL_INSTANCE_JAVA="+string(policy),
		"HPCL_LOCAL_HOME="+filepath.Join(config, ".hpcl"), "HPCL_USER_HOME="+filepath.Join(config, "user"),
		"HPCL_PORTABLE_MINECRAFT="+portableRoot)
	// Let HPCL's native launcher discover an x64 bundled JVM. Its own Java
	// bootstrap remains responsible for its minimum launcher Java version.
	home := filepath.Join(dir, "runtime")
	if image, err := pe.Open(filepath.Join(home, "bin", "javaw.exe")); err == nil {
		if image.Machine == pe.IMAGE_FILE_MACHINE_AMD64 {
			child.Env = append(child.Env, "JAVA_HOME="+home)
		}
		image.Close()
	}
	return child.Run()
}

func main() {
	if err := run(); err != nil {
		fmt.Fprintln(os.Stderr, err)
		fmt.Fprintln(os.Stderr, "Press Enter to close.")
		fmt.Scanln()
		os.Exit(1)
	}
}
