package ru.astronika.photon;

/** Optional QR renderer for the standalone offline development kit. */
public final class ProfileCode {
    @SuppressWarnings({"unchecked","rawtypes"})
    public static int[] pixels(String address,int size) throws ReflectiveOperationException {
        Class format=Class.forName("com.google.zxing.BarcodeFormat");
        Class<?> writer=Class.forName("com.google.zxing.qrcode.QRCodeWriter");
        Object matrix=writer.getMethod("encode",String.class,format,int.class,int.class)
            .invoke(writer.getConstructor().newInstance(),address,Enum.valueOf(format,"QR_CODE"),size,size);
        var get=matrix.getClass().getMethod("get",int.class,int.class);
        int[] pixels=new int[size*size];
        for(int i=0;i<pixels.length;i++)pixels[i]=(Boolean)get.invoke(matrix,i%size,i/size)?0xff000000:0xffffffff;
        return pixels;
    }
}
