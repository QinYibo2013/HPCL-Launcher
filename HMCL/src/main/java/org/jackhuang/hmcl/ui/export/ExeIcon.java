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

import org.jetbrains.annotations.NotNullByDefault;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.*;
import java.nio.file.*;
import java.util.*;
import java.util.List;

/// Converts an explicitly selected image into the Windows icon group and its PNG images.
@NotNullByDefault
final class ExeIcon {
    /// The Windows resource group uses a zero byte for 256.
    static final int[] SIZES = {16,24,32,48,64,128,256};
    /// Normalized image with no source metadata.
    final byte[][] frames = new byte[SIZES.length][];

    /// Decode only a bounded image and resample from the original at each target size.
    ExeIcon(Path source, boolean crop) throws IOException {
        this(Files.newInputStream(source), crop);
    }

    /// Takes ownership of the bounded input stream.
    ExeIcon(InputStream input, boolean crop) throws IOException {
        try (input) {
            byte[] data = input.readNBytes(16 * 1024 * 1024 + 1);
            if (data.length > 16 * 1024 * 1024) throw new IOException("图片不能超过 16 MiB");
            BufferedImage image = decode(data);
            for (int i=0; i<SIZES.length; i++) {
                int s = SIZES[i];
                var canvas = new BufferedImage(s,s,BufferedImage.TYPE_INT_ARGB);
                Graphics2D g = canvas.createGraphics();
                try {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    int w = image.getWidth(), h = image.getHeight();
                    double scale = (double)s / (crop ? Math.min(w,h) : Math.max(w,h));
                    int x = Math.max(1,(int)Math.round(w*scale)), y = Math.max(1,(int)Math.round(h*scale));
                    g.drawImage(image,(s-x)/2,(s-y)/2,x,y,null);
                } finally { g.dispose(); }
                var out = new ByteArrayOutputStream();
                ImageIO.write(canvas,"png",out);
                frames[i] = out.toByteArray();
            }
        } catch (RuntimeException e) {
            throw new IOException("无效的图标或图片",e);
        }
    }

    /// Import HPCL's generated instance icon when there is no custom file on disk.
    static ExeIcon fromPixels(int width, int height, int[] pixels, boolean crop) throws IOException {
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        var bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        return new ExeIcon(new ByteArrayInputStream(bytes.toByteArray()), crop);
    }

    /// Pick the highest resolution ICO entry, supporting PNG and indexed or true-colour DIBs.
    private static BufferedImage decode(byte[] data) throws IOException {
        var b = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        if (b.getInt(0)==65536) {
            int best=-1, pos=0;
            for (int i=0; i<Short.toUnsignedInt(b.getShort(4)); i++) {
                int p=6+16*i, score=((b.get(p)-1 & 255)+1)*256+Short.toUnsignedInt(b.getShort(p+6));
                if (score>best) { best=score; pos=p; }
            }
            int off=b.getInt(pos+12), len=b.getInt(pos+8);
            Objects.checkFromIndexSize(off,len,data.length);
            if (len<8 || pos==0) throw new IOException("ICO 目录无效");
            data=Arrays.copyOfRange(data,off,off+len);
            b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt(0)!=0x474e5089) {
                int w=b.getInt(4), h=b.getInt(8)/2, bits=Short.toUnsignedInt(b.getShort(14));
                int header=b.getInt(0);
                if (w<1||w>256||h<1||h>256||header<40||header>124||b.getInt(16)!=0||
                        !Set.of(1,4,8,24,32).contains(bits)) throw new IOException("不支持该 ICO 编码，请改用 PNG");
                int start=header+(bits<=8?4*(1<<bits):0), stride=((w*bits+31)/32)*4;
                int mask=start+h*stride;
                var image=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
                boolean alpha=false;
                if (bits==32) for(int i=start+3;i<mask;i+=4) alpha|=data[i]!=0;
                for(int y=0;y<h;y++) for(int x=0;x<w;x++){
                    int p=start+y*stride+x*bits/8;
                    int rgb;
                    if(bits<=8){
                        int index=(data[p] >>> (8-bits-x*bits%8)) & ((1<<bits)-1);
                        rgb=b.getInt(header+index*4);
                    }else rgb=(data[p]&255)|((data[p+1]&255)<<8)|((data[p+2]&255)<<16);
                    int m=mask+y*((w+31)/32*4)+x/8;
                    int a=alpha?data[p+3]&255:m<data.length&&(data[m]&(128>>x%8))!=0?0:255;
                    image.setRGB(x,h-y-1,(a<<24)|(rgb&0xffffff));
                }
                return image;
            }
        }
        try (var in=ImageIO.createImageInputStream(new ByteArrayInputStream(data))) {
            var readers=ImageIO.getImageReaders(in);
            if(!readers.hasNext()) throw new IOException("图片格式不支持");
            var reader=readers.next();
            try {
                reader.setInput(in);
                if((long)reader.getWidth(0)*reader.getHeight(0)>16777216L) throw new IOException("图片分辨率过大");
                return reader.read(0);
            } finally { reader.dispose(); }
        }
    }

    /// Align section data and resource records.
    private static int align(int n,int a) {return (n+a-1)/a*a;}

    /// Append a new resource section before the overlay. Copy the old directory unchanged
    /// except for the root. Rebase embedded data RVAs so Windows can load the manifest.
    byte[] apply(byte[] exe) throws IOException {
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
        int icons=directory(res,SIZES.length);
        var group=ByteBuffer.allocate(6+14*SIZES.length).order(ByteOrder.LITTLE_ENDIAN);
        group.putShort((short)0).putShort((short)1).putShort((short)SIZES.length);
        for(int i=0;i<SIZES.length;i++){
            byte s=(byte)SIZES[i];
            group.put(s).put(s).putShort((short)0).putShort((short)1).putShort((short)32)
                 .putInt(frames[i].length).putShort((short)(i+1));
            leaf(res,icons+8*i,i+1,base,frames[i]);
        }
        root.put(14,res.position()|Integer.MIN_VALUE);
        leaf(res,directory(res,1),1,base,group.array());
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
