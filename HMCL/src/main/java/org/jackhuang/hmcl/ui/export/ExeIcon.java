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

    byte[] apply(byte[] exe) throws IOException {
        return PeIcons.apply(exe, SIZES, frames, 1);
    }
}
