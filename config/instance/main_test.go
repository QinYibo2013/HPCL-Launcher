package main

import (
	"archive/zip"
	"bytes"
	"os"
	"path/filepath"
	"testing"
)

func fixture(t *testing.T, names []string) string {
	t.Helper()
	p := filepath.Join(t.TempDir(), "中文 package.exe")
	f, err := os.Create(p)
	if err != nil {
		t.Fatal(err)
	}
	if _, err = f.Write([]byte("MZfixture")); err != nil {
		t.Fatal(err)
	}
	w := zip.NewWriter(f)
	for _, name := range names {
		entry, err := w.CreateHeader(&zip.FileHeader{Name: name, Method: zip.Store})
		if err != nil {
			t.Fatal(err)
		}
		if _, err = entry.Write([]byte("fixture-body")); err != nil {
			t.Fatal(err)
		}
	}
	if err = w.Close(); err != nil {
		t.Fatal(err)
	}
	if err = f.Close(); err != nil {
		t.Fatal(err)
	}
	return p
}

func TestPackage(t *testing.T) {
	p := fixture(t, []string{"HPCL.exe", "modpack.mrpack", "java-policy.txt", "runtime/bin/java.exe"})
	base := t.TempDir()
	dir, err := prepare(p, base)
	if err != nil {
		t.Fatal(err)
	}
	if again, err := prepare(p, base); err != nil || again != dir {
		t.Fatal("reuse", again, err)
	}
	altered := filepath.Join(dir, "HPCL.exe")
	if err = os.WriteFile(altered, []byte("changed"), 0600); err != nil {
		t.Fatal(err)
	}
	if _, err = prepare(p, base); err == nil {
		t.Fatal("changed file accepted")
	}
	if data, _ := os.ReadFile(altered); string(data) != "changed" {
		t.Fatal("overwrote file")
	}
}

func TestRejectedEntries(t *testing.T) {
	for _, extra := range []string{"runtime/../escape", "runtime/a:b", "runtime/a\\b", "HPCL.exe", "runtime/CON", "other"} {
		t.Run(extra, func(t *testing.T) {
			p := fixture(t, []string{"HPCL.exe", "modpack.mrpack", "java-policy.txt", extra})
			if _, err := prepare(p, t.TempDir()); err == nil {
				t.Fatal("accepted unexpected entry")
			}
		})
	}
}

func TestCorruption(t *testing.T) {
	p := fixture(t, []string{"HPCL.exe", "modpack.mrpack", "java-policy.txt"})
	data, err := os.ReadFile(p)
	if err != nil {
		t.Fatal(err)
	}
	i := bytes.Index(data, []byte("fixture-body"))
	data[i] ^= 1
	if err = os.WriteFile(p, data, 0600); err != nil {
		t.Fatal(err)
	}
	if _, err = prepare(p, t.TempDir()); err == nil {
		t.Fatal("accepted corrupt payload")
	}
}

func TestExportedPackage(t *testing.T) {
	p := os.Getenv("HPCL_TEST_PACKAGE")
	if p == "" {
		t.Skip("requires UI export")
	}
	dir, err := prepare(p, t.TempDir())
	if err != nil {
		t.Fatal(err)
	}
	if err = validatePack(filepath.Join(dir, "modpack.mrpack")); err != nil {
		t.Fatal(err)
	}
	z, err := zip.OpenReader(filepath.Join(dir, "modpack.mrpack"))
	if err != nil {
		t.Fatal(err)
	}
	defer z.Close()
	for _, file := range z.File {
		if file.Name != "modrinth.index.json" && file.Name != "client-overrides/" {
			t.Fatalf("unexpected default payload: %s", file.Name)
		}
	}
	jar, err := zip.OpenReader(filepath.Join(dir, "HPCL.exe"))
	if err != nil {
		t.Fatal(err)
	}
	defer jar.Close()
	if _, err = jar.Open("org/jackhuang/hmcl/Main.class"); err != nil {
		t.Fatal(err)
	}
}

func TestPortableWorldLocation(t *testing.T) {
	packageDir := t.TempDir()
	executable := filepath.Join(t.TempDir(), "我的游戏.exe")
	if root, err := portableGameFolder(executable, packageDir); root != "" || err != nil {
		t.Fatal("ordinary EXE must not require .minecraft", root, err)
	}
	if err := os.WriteFile(filepath.Join(packageDir, "portable-world.txt"), []byte("1"), 0600); err != nil {
		t.Fatal(err)
	}
	if _, err := portableGameFolder(executable, packageDir); err == nil {
		t.Fatal("portable EXE accepted with missing sibling folder")
	}
	root := filepath.Join(filepath.Dir(executable), ".minecraft")
	if err := os.MkdirAll(filepath.Join(root, "saves"), 0700); err != nil {
		t.Fatal(err)
	}
	if actual, err := portableGameFolder(executable, packageDir); actual != root || err != nil {
		t.Fatal("did not resolve sibling game directory", actual, err)
	}
}
