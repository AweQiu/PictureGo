package com.ylh.picturego.utils;

import java.awt.*;

public class ColorUtil {

    /**
     * 计算两个颜色的相似度
     *
     * @param color1 颜色1
     * @param color2 颜色2
     * @return 相似度，取值范围为[0, 1]，值越接近1表示越相似
     */
    public static double calculateSimilarity(Color color1, Color color2) {
        // 获取颜色的RGB值
        int red1 = color1.getRed();
        int green1 = color1.getGreen();
        int blue1 = color1.getBlue();
        int red2 = color2.getRed();
        int green2 = color2.getGreen();
        int blue2 = color2.getBlue();
        // 计算欧氏距离
        double distance = Math.sqrt(Math.pow(red1 - red2, 2) + Math.pow(green1 - green2, 2) + Math.pow(blue1 - blue2, 2));
        // 计算相似度
        return 1 - distance / Math.sqrt(3 * 255 * 255);
    }

    /**
     * 计算两个颜色的相似度
     *
     * @param hexColor1 十六进制颜色值1
     * @param hexColor2 十六进制颜色值2
     * @return 相似度，取值范围为[0, 1]，值越接近1表示越相似
     */
    public static double calculateSimilarity(String hexColor1, String hexColor2) {
        // 将十六进制颜色值转换为Color对象
        Color c1 = Color.decode(hexColor1);
        Color c2 = Color.decode(hexColor2);
        // 计算相似度
        return calculateSimilarity(c1, c2);
    }

    public static double getStandardColor(Color color1, Color color2) {
        return 0;
    }
}
