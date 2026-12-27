package cn.edu.buaa.soft.polypet.plugin.petoverlay;

import cn.edu.buaa.soft.polypet.api.service.overlay.*;
import javafx.beans.InvalidationListener;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.stage.Popup;
import javafx.stage.Window;
import static cn.edu.buaa.soft.polypet.plugin.petoverlay.LayoutEngine.*;

/** 每个请求一个小型非聚焦 Popup。内容只挂到一个父节点，隐藏时保留，撤销时断开。 */
final class PopupHost {
    private final OverlayEntry entry;
    private final Popup popup = new Popup();
    private final StackPane box = new StackPane();
    private final Runnable request;
    private final Runnable promote;
    private final InvalidationListener changed;
    private final EventHandler<MouseEvent> drag = this::drag;
    private StandardViews status;
    private Button fold;
    private Node node, grip;
    private Rect fixed, last, lastPet, area;
    private long revision = -1;
    private boolean dragging;
    private double dx,dy;
    private Size size;

    PopupHost(OverlayEntry entry, Runnable request, Runnable promote) {
        this.entry = entry;
        this.request = request;
        this.promote = promote;
        changed = ignored -> request.run();
        popup.setAutoHide(false);
        popup.setHideOnEscape(false);
        popup.setAutoFix(false);
        box.setPickOnBounds(false);
        popup.getContent().add(box);
        box.hoverProperty().addListener(changed);
        popup.widthProperty().addListener(changed);
        popup.heightProperty().addListener(changed);
    }

    void create() {
        Object value = entry.value();
        if (value instanceof CardSpec spec) {
            entry.dispatch(() -> {
                var content = spec.factory().get();
                if (entry.state()==OverlayState.DISPOSED) return;
                attach(content.root());
                grip = content.grip();
                if (grip != null) grip.addEventFilter(MouseEvent.ANY,drag);
                fold = StandardViews.button("展开 · " + spec.title(), promote);
                fold.setMaxWidth(160);
                request.run();
            });
        } else if (value instanceof OverlayStatus) {
            status = new StandardViews();
            attach(status.status(entry));
        } else if (value instanceof Notice n) attach(StandardViews.notice(entry,n));
    }

    private void attach(Node root) {
        if (root.getParent()!=null || root.getScene()!=null) throw new IllegalArgumentException("卡片节点已被使用");
        node = root;
        box.getChildren().setAll(node);
        node.layoutBoundsProperty().addListener(changed);
        node.visibleProperty().addListener(changed);
        node.opacityProperty().addListener(changed);
        if (node instanceof Region r) {
            r.prefWidthProperty().addListener(changed);
            r.prefHeightProperty().addListener(changed);
        }
    }

    private void drag(MouseEvent e) {
        if (e.getEventType()==MouseEvent.MOUSE_PRESSED && e.isPrimaryButtonDown()) {
            dx = e.getScreenX()-popup.getX();
            dy = e.getScreenY()-popup.getY();
        } else if (e.getEventType()==MouseEvent.MOUSE_DRAGGED && e.isPrimaryButtonDown() && size!=null) {
            dragging = true;
            fixed = new Rect(e.getScreenX()-dx,e.getScreenY()-dy,size.w(),size.h()).inside(area);
            ((CardHandle)entry).pin();
            e.consume();
        } else if (e.getEventType()==MouseEvent.MOUSE_RELEASED && dragging) {
            dragging = false;
            request.run();
        }
    }

    boolean hovered() { return popup.isShowing() && box.isHover(); }

    Item measure(Rect pet, Rect workArea, boolean selected) {
        if (node == null) return null;
        area = workArea;
        Object value = entry.value();
        if (value instanceof OverlayStatus s) status.update(s);
        boolean folded = !box.getChildren().contains(node);
        if (!folded || size == null || node instanceof Region) {
            box.applyCss();
            double w = Math.ceil(node.prefWidth(-1));
            double h = Math.ceil(node.prefHeight(w));
            size = new Size(w,h);
        }
        Size min = null;
        if (node instanceof Region r && value instanceof CardSpec && r.getMinWidth()>0 && r.getMinHeight()>0) {
            min = new Size(Math.min(size.w(),Math.ceil(r.getMinWidth())),
                    Math.min(size.h(),Math.ceil(r.getMinHeight())));
        }
        boolean collapsed = false;
        if (entry instanceof OverlayEntry.Card c) {
            if (c.following()) {
                if (fixed != null) last = null;
                fixed = null;
            }
            else if (fixed==null) fixed = last != null ? last :
                    new Rect(workArea.right()-size.w()-12,workArea.bottom()-size.h()-12,size.w(),size.h());
            collapsed = c.collapsed();
        }
        Rect previous = null;
        if (last!=null && !folded && last.width()==size.w() && last.height()==size.h()) {
            previous = last.move(pet.x()-lastPet.x(),pet.y()-lastPet.y());
            // 长时间贴边后解除钳制，防止跟随偏移不断累积。
            if (Math.abs(previous.cx()-pet.cx())>size.w()+pet.width()+80
                    || Math.abs(previous.cy()-pet.cy())>size.h()+pet.height()+80) previous = null;
        }
        int priority = value instanceof CardSpec c ? c.priority()
                : value instanceof Notice ? 60+NoticeQueue.priority(entry)*20 : 40;
        return new Item(entry.id(),size,min,fold==null ? null : new Size(160,38),
                selected ? Integer.MAX_VALUE : priority,selected || dragging || hovered(),collapsed,fixed,previous);
    }

    /** 返回 true 时下一帧还需复核。展示尺寸、位置与内容版本均稳定才能发可见回执。 */
    boolean place(Window owner, Rect pet, Placement p) {
        if (p.mode()==Mode.WAIT) {
            hide(p.reason()==Reason.USER ? OverlayState.COLLAPSED : OverlayState.PENDING);
            return false;
        }
        Node target = p.mode()==Mode.FOLDED ? fold : node;
        Rect r = p.bounds();
        boolean moved = !r.equals(last) || !popup.isShowing() || revision!=entry.revision()
                || !box.getChildren().contains(target);
        if (moved) {
            if (!box.getChildren().contains(target)) box.getChildren().setAll(target);
            box.setMinSize(r.width(),r.height());
            box.setPrefSize(r.width(),r.height());
            box.setMaxSize(r.width(),r.height());
            box.resize(r.width(),r.height());
            box.applyCss();
            box.layout();
            if (!popup.isShowing()) popup.show(owner,r.x(),r.y());
            if (Math.abs(popup.getX()-r.x())>.25) popup.setX(r.x());
            if (Math.abs(popup.getY()-r.y())>.25) popup.setY(r.y());
            last = r;
            revision = entry.revision();
        }
        lastPet = pet;
        // 同一个按钮留在原位时，折叠原因也可能由空间不足变成用户主动收起，或反过来。
        if (target==fold) {
            entry.transition(p.reason()==Reason.USER ? OverlayState.COLLAPSED : OverlayState.FOLDED);
        } else if (!moved) {
            Rect actual = WindowTracker.bounds(popup);
            boolean visible = actual!=null && node.isVisible() && node.getOpacity()>0
                    && node.localToScreen(node.getBoundsInLocal())!=null
                    && Math.abs(actual.x()-r.x())<=1 && Math.abs(actual.y()-r.y())<=1
                    && actual.width()<=r.width()+1 && actual.height()<=r.height()+1;
            entry.transition(visible ? OverlayState.VISIBLE : OverlayState.PENDING);
        }
        return moved;
    }

    void hide(OverlayState reason) {
        if (popup.isShowing()) popup.hide();
        entry.transition(reason);
    }

    void close() {
        box.hoverProperty().removeListener(changed);
        popup.widthProperty().removeListener(changed);
        popup.heightProperty().removeListener(changed);
        if (grip!=null) grip.removeEventFilter(MouseEvent.ANY,drag);
        if (node!=null) {
            node.layoutBoundsProperty().removeListener(changed);
            node.visibleProperty().removeListener(changed);
            node.opacityProperty().removeListener(changed);
        }
        if (node instanceof Region r) {
            r.prefWidthProperty().removeListener(changed);
            r.prefHeightProperty().removeListener(changed);
        }
        popup.hide();
        box.getChildren().clear();
        popup.getContent().clear();
        node = grip = fold = null;
    }
}
