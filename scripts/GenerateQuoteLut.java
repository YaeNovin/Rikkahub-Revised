import hct.Hct;
import java.io.*;
import java.util.zip.GZIPOutputStream;

/** Run with the project's compiled Material Color Utilities and Kotlin stdlib.
 * This preserves the runtime buildPixels equations, including wrapped hue columns. */
class GenerateQuoteLut {
    public static void main(String[] args) throws Exception {
        File target = new File(args[0]);
        target.getParentFile().mkdirs();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(new FileOutputStream(target)))) {
            out.writeInt(0x514C5554); out.writeInt(1);
            out.writeInt(362); out.writeInt(256); out.writeInt(4);
            for (int chroma : new int[]{120, 0, 24, 64}) {
                out.writeInt(chroma);
                int[] pixels = new int[362 * 256];
                for (int hue = 0; hue < 360; hue++) for (int row = 0; row < 256; row++)
                    pixels[row * 362 + hue + 1] = Hct.Companion.from((double) hue, (double) chroma, row * 100.0 / 255).toInt();
                for (int row = 0; row < 256; row++) {
                    pixels[row * 362] = pixels[row * 362 + 360];
                    pixels[row * 362 + 361] = pixels[row * 362 + 1];
                }
                for (int pixel : pixels) out.writeInt(pixel);
            }
        }
        System.out.println("Exact MCU quote LUT: " + target.length() + " bytes");
    }
}
