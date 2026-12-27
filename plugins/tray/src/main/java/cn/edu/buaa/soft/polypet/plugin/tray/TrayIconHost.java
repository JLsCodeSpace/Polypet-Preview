package cn.edu.buaa.soft.polypet.plugin.tray;

import cn.edu.buaa.soft.polypet.api.Disposable;

import javax.imageio.ImageIO;
import java.awt.AWTException;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

/**
 * 系统托盘里的图标。JavaFX 没有托盘 API，所以借用 JDK 自带的 AWT（{@link TrayIcon}），不引入新库。
 *
 * <p>图标不带 AWT 菜单：AWT 原生菜单显示中文会变成方块或发虚，样式也无法与桌宠菜单统一。
 * 用户点击图标时只报告点击的屏幕位置，由调用方弹出 JavaFX 菜单（见 {@link TrayPopup}）。
 * 在 Windows 上 AWT 与 JavaFX 都使用按显示缩放换算后的逻辑坐标，位置可以直接交给 JavaFX。
 */
final class TrayIconHost {

    /** 用户点击了托盘图标。在 AWT 的事件线程上调用，不要在这里直接改 JavaFX 界面。 */
    @FunctionalInterface
    interface MenuRequest {

        /** 点击处的屏幕坐标。 */
        void at(int screenX, int screenY);
    }

    private static final String TOOLTIP = "Polypet 百态";

    private final TrayIcon icon;

    private TrayIconHost(BufferedImage image, MenuRequest onMenuRequest) {
        icon = new TrayIcon(image, TOOLTIP);
        icon.setImageAutoSize(true);
        icon.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent event) {
                if (event.getButton() == MouseEvent.BUTTON1 || event.getButton() == MouseEvent.BUTTON3) {
                    onMenuRequest.at(event.getXOnScreen(), event.getYOnScreen());
                }
            }
        });
    }

    /**
     * 把图标放进系统托盘。
     *
     * @param onMenuRequest 左键或右键单击图标时调用
     * @return 从托盘移除图标的撤销函数，重复调用无害
     * @throws IllegalStateException 当前系统没有托盘
     * @throws IOException           插件自带的图标图片缺失或损坏
     * @throws AWTException          托盘拒绝添加图标
     */
    static Disposable install(MenuRequest onMenuRequest) throws IOException, AWTException {
        if (!SystemTray.isSupported()) {
            throw new IllegalStateException("当前系统不支持托盘图标");
        }
        TrayIconHost host = new TrayIconHost(readImage(), onMenuRequest);
        SystemTray.getSystemTray().add(host.icon);
        return () -> SystemTray.getSystemTray().remove(host.icon);
    }

    private static BufferedImage readImage() throws IOException {
        try (InputStream input = TrayIconHost.class.getResourceAsStream("tray-icon.png")) {
            if (input == null) {
                throw new IOException("缺少托盘图标 tray-icon.png");
            }
            BufferedImage image = ImageIO.read(input);
            if (image == null) {
                throw new IOException("托盘图标 tray-icon.png 无法解码");
            }
            return image;
        }
    }
}
