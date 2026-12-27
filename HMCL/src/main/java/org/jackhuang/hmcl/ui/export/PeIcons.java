/*
 * Hello Minecraft! Launcher
 * Copyright (C) 2026  huangyuhui <huanghongxun2008@126.com> and contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package org.jackhuang.hmcl.ui.export;

import javax.imageio.ImageIO;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;

/// Shared PE resource writer. Its build entry point runs directly from source with the JDK.
final class PeIcons {
    public static void main(String[] args) throws IOException {
        Path output = Path.of(args[2]);
        Path icons = Files.createDirectories(output.resolve("window"));
        var original = ImageIO.read(Path.of(args[0]).toFile());
        if (original == null || original.getWidth() != 512 || original.getHeight() != 512)
            throw new IOException("Expected the original 512px HPCL logo");
        int[] sizes = {16, 20, 24, 28, 32, 40, 48, 56, 64, 96, 128, 256};
        byte[][] frames = new byte[sizes.length][];
        for (int i = 0; i < sizes.length; i++) {
            int size = sizes[i];
            var image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
            var graphics = image.createGraphics();
            try {
                // The logo uses a pixel grid. Sample every size directly from the master.
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                        RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                graphics.drawImage(original, 0, 0, size, size, null);
            } finally {
                graphics.dispose();
            }
            var buffer = new ByteArrayOutputStream();
            ImageIO.write(image, "png", buffer);
            frames[i] = buffer.toByteArray();
            Files.write(icons.resolve(size + ".png"), frames[i]);
        }
        byte[] launcher = Files.readAllBytes(Path.of(args[1]));
        Files.write(output.resolve("HMCLauncher.exe"), apply(launcher, sizes, frames, 107));
    }

    /// Align section data and resource records.
    private static int align(int n,int a) {return (n+a-1)/a*a;}

    /// Append a new resource section before the overlay. Copy the old directory unchanged
    /// except for the root. Rebase embedded data RVAs so Windows can load the manifest.
    static byte[] apply(byte[] exe, int[] sizes, byte[][] frames, int groupId) throws IOException {
        var b=ByteBuffer.wrap(exe).order(ByteOrder.LITTLE_ENDIAN);
        int pe=b.getInt(60), opt=pe+24, count=Short.toUnsignedInt(b.getShort(pe+6));
        int sec=opt+Short.toUnsignedInt(b.getShort(pe+20)), next=sec+40*count;
        int dirs=opt+(b.getShort(opt)==0x20b?112:96);
        int fa=b.getInt(opt+36), sa=b.getInt(opt+32);
        if(b.getInt(pe)!=0x4550 || next+40>b.getInt(opt+60) || b.getInt(dirs+32)!=0)
            throw new IOException("外壳没有可用的 PE 资源节空间或已签名");
        int base=align(b.getInt(opt+56),sa), raw=align(exe.length,fa);
        int old=b.getInt(dirs+16), size=b.getInt(dirs+20);
        var res=ByteBuffer.allocate(size+1024*1024).order(ByteOrder.LITTLE_ENDIAN);
        Map<Integer,Integer> root=new TreeMap<>(Integer::compareUnsigned);
        for(int i=0;i<count;i++){
            int s=sec+40*i, delta=old-b.getInt(s+12);
            if(old!=0 && delta>=0 && delta<b.getInt(s+16)){
                int p=b.getInt(s+20)+delta;
                if(b.getShort(p+12)!=0) throw new IOException("外壳含未知命名资源");
                res.put(exe,p,size);
                for(int j=0;j<Short.toUnsignedInt(b.getShort(p+14));j++)
                    root.put(b.getInt(p+16+8*j),b.getInt(p+20+8*j));
                break;
            }
        }
        // The original directory starts immediately after its own root. Move the old
        // directory to a non-overlapping offset, rebasing relative child offsets.
        int shift=align(16+8*(root.size()+2),8);
        if(size!=0){
            System.arraycopy(res.array(),0,res.array(),shift,size);
            for(var entry:root.entrySet()){
                if(entry.getKey()==3||entry.getKey()==14) continue;
                int child=entry.getValue()&0x7fffffff;
                relocate(res,shift,child,2,base+shift-old);
                entry.setValue((child+shift)|Integer.MIN_VALUE);
            }
        }
        res.position(align(shift+size,4));
        root.put(3,res.position()|Integer.MIN_VALUE);
        int icons=directory(res,sizes.length);
        var group=ByteBuffer.allocate(6+14*sizes.length).order(ByteOrder.LITTLE_ENDIAN);
        group.putShort((short)0).putShort((short)1).putShort((short)sizes.length);
        for(int i=0;i<sizes.length;i++){
            byte s=(byte)sizes[i];
            group.put(s).put(s).putShort((short)0).putShort((short)1).putShort((short)32)
                 .putInt(frames[i].length).putShort((short)(i+1));
            leaf(res,icons+8*i,i+1,base,frames[i]);
        }
        root.put(14,res.position()|Integer.MIN_VALUE);
        leaf(res,directory(res,1),groupId,base,group.array());
        int length=res.position();
        res.position(0);
        directory(res,root.size());
        res.position(16);
        root.forEach((id,offset)->res.putInt(id).putInt(offset));
        int padded=align(length,fa);
        byte[] result=Arrays.copyOf(exe,raw+padded);
        b=ByteBuffer.wrap(result).order(ByteOrder.LITTLE_ENDIAN);
        b.putShort(pe+6,(short)(count+1)).putInt(opt+56,align(base+length,sa)).putInt(opt+64,0);
        b.putInt(opt+8,b.getInt(opt+8)+padded).putInt(dirs+16,base).putInt(dirs+20,length);
        Arrays.fill(result,next,next+40,(byte)0);
        b.position(next);
        b.put(new byte[]{46,104,112,105,99,111,110,0}).putInt(length).putInt(base).putInt(padded).putInt(raw);
        b.putInt(next+36,0x40000040);
        System.arraycopy(res.array(),0,result,raw,length);
        return result;
    }

    /// Retain manifest and version metadata inside the relocated directory.
    private static void relocate(ByteBuffer r,int shift,int dir,int depth,int delta) throws IOException {
        if(depth<=0) throw new IOException("资源树深度错误");
        int p=shift+dir;
        int n=Short.toUnsignedInt(r.getShort(p+12))+Short.toUnsignedInt(r.getShort(p+14));
        for(int i=0;i<n;i++){
            int item=p+16+8*i, name=r.getInt(item), off=r.getInt(item+4);
            if(name<0) r.putInt(item,name+shift);
            if(off<0) relocate(r,shift,off&Integer.MAX_VALUE,depth-1,delta);
            else r.putInt(shift+off,r.getInt(shift+off)+delta);
            r.putInt(item+4,off+shift);
        }
    }

    /// Reserve IMAGE_RESOURCE_DIRECTORY and its entries.
    private static int directory(ByteBuffer r,int n){
        r.putLong(0).putInt(0).putShort((short)0).putShort((short)n);
        int pos=r.position();
        r.position(pos+8*n);
        return pos;
    }

    /// Write a neutral language leaf.
    private static void leaf(ByteBuffer r,int slot,int id,int base,byte[] bytes){
        r.putInt(slot,id).putInt(slot+4,r.position()|Integer.MIN_VALUE);
        int language=directory(r,1);
        r.putInt(language,0).putInt(language+4,r.position());
        r.putInt(base+r.position()+16).putInt(bytes.length).putLong(0).put(bytes);
        r.position(align(r.position(),4));
    }
}
