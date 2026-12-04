package com.lzt841.gdxui;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.data.UiDataTable;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.widget.*;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

/** Actual Stage input, geometry assertions and GL screenshots of shared component regressions. */
public final class ComponentExperienceQaLauncher extends UiApplication {
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final StringBuilder report = new StringBuilder(), manifest = new StringBuilder("file\twidth\theight\n");
    private int index, frames, phase, count;
    private boolean finished;
    private UiPanel panel;
    private UiButton button, other;
    private UiLabel label;
    private UiAlert alert;
    private UiEmpty empty;
    private UiNumberField number;
    private UiSegmentedControl segmented;
    private UiChip chip;
    private UiSelect select;
    private UiScrollPane pane;
    private UiOverlays.ContextMenu menu;
    private UiOverlays.Dialog dialog, secondDialog;
    private UiTextArea area;
    private UiBreadcrumb breadcrumb;
    private UiPagination pagination;
    private UiDataTable table;
    private UiTreeView tree;
    private UiTreeView.Node branch;
    private UiAccordion accordion;
    private UiAvatar avatar;
    private Action unrelatedAction;
    private int stableCells;
    private float stableHeight;
    private final class Step {
        final String name; final Runnable setup, action, verify;
        Step(String name, Runnable setup, Runnable action, Runnable verify) { this.name=name;this.setup=setup;this.action=action;this.verify=verify; }
    }
    private ComponentExperienceQaLauncher(int width,int height,String output) { this.width=width;this.height=height;this.output=output; }
    public static void main(String[] args) {
        UiFreeType.installDefault();
        int w=Integer.parseInt(args[0]), h=Integer.parseInt(args[1]);
        Lwjgl3ApplicationConfiguration config=new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI component experience QA");config.setWindowedMode(w,h);
        config.setDecorated(false);config.setInitialVisible(false);config.useVsync(false);config.setForegroundFPS(60);
        config.setBackBufferConfig(8,8,8,8,24,8,4);
        new Lwjgl3Application(new ComponentExperienceQaLauncher(w,h,args[2]),config);
    }
    @Override protected void build(UiContext ui,UiStage stage) {
        ui.setReducedMotion(true);ui.fonts().maxGlyphsPerUpdate=256;
        for(final boolean dark:new boolean[]{false,true}) {
            final String p=dark?"dark/":"light/";
            add(p+"typography-100",()->typography(dark,1),()->{},()->{
                near(label.getPrefHeight(),3*14*1.45f,"Three label lines use matching line boxes");
                check(alert.getPrefHeight()>80,"Wrapped alert reserves all description lines");
            });
            add(p+"typography-200",()->typography(dark,2),()->{},()->{
                near(label.getPrefHeight(),3*14*2*1.45f,"200% typography expands line boxes");
                near(label.getPrefWidth(),Math.max(ui.fonts().mediumWidth("第一行 中文 😀",14),Math.max(ui.fonts().mediumWidth("Second line",14),ui.fonts().mediumWidth("Third line",14))),"Medium labels measure their actual face");
            });
            add(p+"display-elements-resize",()->{
                base(dark,"Display / 头像与加载反馈");avatar=new UiAvatar(ui,"Alex Lee").status(UiAvatar.Status.ONLINE);avatar.setBounds(24,height-220,80,80);stage.addActor(avatar);
                UiAvatar second=UiAvatar.text(ui,"😀").tone(UiAvatar.Tone.NEUTRAL);second.setBounds(130,height-220,120,60);stage.addActor(second);
                UiSkeleton skeleton=new UiSkeleton(ui,UiSkeleton.Shape.TEXT);skeleton.setBounds(24,height-330,width-48,60);stage.addActor(skeleton);
                UiProgressBar progress=new UiProgressBar(ui,.65f);progress.setBounds(24,height-380,width-48,8);stage.addActor(progress);
            },()->{},()->{
                Vector2 at=point(avatar,6,6);byte[] pixel=ScreenUtils.getFrameBufferPixels(Math.round(at.x),Math.round(at.y),1,1,false);
                check(Math.abs((pixel[0]&255)/255f-ui.theme().background.r)<.035f&&Math.abs((pixel[1]&255)/255f-ui.theme().background.g)<.035f,"A resized circle avatar keeps circular corners at its actual allocated size");
            });
            add(p+"live-localization",()->{
                base(dark,"Live localization / 即时语言切换");
                label=new UiLabel(ui,"").localize("action.confirm");label.setBounds(24,height-150,width-48,44);stage.addActor(label);
                empty=new UiEmpty(ui);empty.setBounds(24,100,width-48,300);stage.addActor(empty);
            },()->{
                ui.setLocale("zh-CN");check("确定".equals(label.getText()),"Label text updates before its next draw");
                check("暂无数据".equals(empty.getHeading()),"Default empty state follows the live catalog");
            },()->{});
            add(p+"empty-action-replacement",()->{
                base(dark,"Empty state / 可替换操作");empty=new UiEmpty(ui).action("Reload / 重新加载",()->{});
                empty.setBounds(24,100,width-48,height-210);stage.addActor(empty);stableCells=empty.getCells().size;
                stableHeight=empty.getPrefHeight();
            },()->{
                stableHeight=empty.getPrefHeight();
                for(int i=0;i<12;i++) empty.action(null,null).action("Reload / 重新加载",()->{});
            },()->{check(empty.getCells().size==stableCells,"Replacing the empty action reuses one native cell");near(empty.getPrefHeight(),stableHeight,"Action replacement adds no phantom row spacing");});
            add(p+"keyboard-focus-cancellation",()->{
                base(dark,"Keyboard focus cancellation");count=0;button=button("Hold Space",24,height-160,()->count++);other=button("Next focus",24,height-220,()->{});
            },()->{
                stage.setKeyboardFocus(button);stage.keyDown(Input.Keys.SPACE);check(button.isPressed(),"Keyboard press arms button");
                key(Input.Keys.TAB);stage.keyUp(Input.Keys.SPACE);
            },()->{check(!button.isPressed()&&count==0,"Losing focus cancels an armed keyboard activation");check(stage.getKeyboardFocus()==other,"Tab reaches the next control");});
            add(p+"disabled-parent-focus",()->{
                base(dark,"Disabled groups / 焦点遍历");Group disabled=new Group();disabled.setTouchable(Touchable.disabled);
                button=new UiButton(ui,"Disabled parent child");button.setBounds(24,height-160,220,44);disabled.addActor(button);stage.addActor(disabled);
                other=button("Available control",24,height-220,()->{});
            },()->{stage.setKeyboardFocus(null);key(Input.Keys.TAB);},()->check(stage.getKeyboardFocus()==other,"Tab skips descendants of a disabled parent"));
            add(p+"segmented-release-outside",()->{
                base(dark,"Segmented control / 取消拖出");segmented=new UiSegmentedControl(ui,"Day","Week","Month");segmented.setBounds(24,height-170,width-48,44);stage.addActor(segmented);
            },()->drag(point(segmented,segmented.getWidth()*.8f,22),point(segmented,segmented.getWidth()*.8f,70)),()->check(segmented.getSelectedIndex()==0,"Releasing above a segment does not select it"));
            add(p+"chip-dismiss-outside",()->{
                base(dark,"Chip / 关闭区边界");count=0;chip=new UiChip(ui,"Filter / 筛选").dismissible(()->count++);chip.setBounds(24,height-170,180,44);stage.addActor(chip);
            },()->drag(point(chip,165,22),point(chip,220,22)),()->check(count==0,"Dragging beyond the close target does not dismiss"));
            add(p+"number-decimal-and-readonly",()->{
                base(dark,"Numeric input / 小数与只读");number=new UiNumberField(ui,0,10,1,.1f);number.setBounds(24,height-170,width-48,44);stage.addActor(number);number.validate();
            },()->{
                check("0.1".equals(number.editor().getText()),"Decimal values use shortest float text");number.editor().setText("0.9");tap(number.incrementButton());
                near(number.getValue(),1,"Increment moves to the next directional tick");number.editor().setText("-");stage.setKeyboardFocus(number.editor());stage.setKeyboardFocus(null);
                check("1".equals(number.editor().getText()),"Leaving transient numeric text restores the committed value");number.readOnly(true);
            },()->check(number.incrementButton().isDisabled()&&number.decrementButton().isDisabled(),"Read-only numeric input disables both integrated steppers"));
            add(p+"select-disable-open",()->{
                base(dark,"Select / 禁用时关闭");select=new UiSelect(ui,"First","Second","Third");select.setBounds(24,height-170,width-48,44);stage.addActor(select);
            },()->{select.open();check(select.isOpen(),"Select opens");select.setDisabled(true);},()->check(!select.isOpen()&&stage.getKeyboardFocus()!=select,"Disabling select dismisses it without restoring disabled focus"));
            add(p+"textarea-200-selection",()->{
                base(dark,"Multiline input / 200% 字号");ui.metrics().setFontScale(2);
                area=new UiTextArea(ui).text("中文与 Emoji 😀\nsecond line 👨‍💻\nthird line\n第四行\nlast line").wrap(true).lineNumbers(true).interactionMode(UiTextArea.InteractionMode.MOUSE);
                area.setBounds(24,80,width-48,height-200);stage.addActor(area);stage.setKeyboardFocus(area);
            },()->{
                key(Input.Keys.HOME);area.model().setCaret(0,false);area.setScrollLine(0);Rectangle first=new Rectangle(area.getCaretBounds());
                key(Input.Keys.DOWN);Rectangle second=new Rectangle(area.getCaretBounds());
                near(first.y-second.y,40,"Caret and arrow navigation use the scaled visual line height");area.selectAll();
            },()->check(area.selectedText().equals(area.getText()),"Multiline copy selection retains CJK and complete emoji"));
            add(p+"breadcrumb-release-target",()->{
                base(dark,"Breadcrumb / 路径导航");count=0;breadcrumb=new UiBreadcrumb(ui,"Home","Projects","Current").onNavigate(value->count++);
                breadcrumb.setBounds(24,height-170,width-48,44);stage.addActor(breadcrumb);
            },()->{
                float[] left=(float[])field(breadcrumb,"itemLeft"), itemWidth=(float[])field(breadcrumb,"itemWidth");
                Vector2 a=point(breadcrumb,left[0]+itemWidth[0]*.5f,22),b=point(breadcrumb,left[1]+itemWidth[1]*.5f,22);
                drag(a,b);check(count==0,"Releasing over another breadcrumb cancels navigation");tap(a);
            },()->check(count==1,"An ordinary breadcrumb tap navigates exactly once"));
            add(p+"pagination-repeated-taps",()->{
                base(dark,"Pagination / 连续点击");pagination=new UiPagination(ui,20);pagination.setBounds(24,height-170,width-48,44);stage.addActor(pagination);
            },()->{
                pageTap(1);pageTap(-3);check(pagination.getCurrentPage()==2,"Current-page click does not lock the next arrow");pageTap(-2);
            },()->check(pagination.getCurrentPage()==1,"The previous arrow remains operable"));
            add(p+"table-row-release",()->{
                base(dark,"Data table / 行选择与排序");table=new UiDataTable(ui,"Name / 名称","State / 状态");table.setRows(new String[][]{{"Beta","Ready"},{"Alpha","Draft"},{"Gamma","Done"}});
                table.setBounds(24,height-340,width-48,176);stage.addActor(table);
            },()->{
                drag(point(table,70,110),point(table,70,66));check(table.getSelectedIndex()==-1,"Cross-row release does not select the pressed row");tap(point(table,70,110));
                check(table.getSelectedIndex()==0,"Same-row release selects once");tap(point(table,70,154));
            },()->check("Beta".equals(table.getSelectedRow()[0])&&table.getSelectedIndex()==1,"Sorting retains selected row identity"));
            add(p+"tree-touch-scroll",()->{
                base(dark,"Tree view / 拖动浏览");tree=new UiTreeView(ui);branch=new UiTreeView.Node("Branch / 项目");for(int i=0;i<30;i++)branch.add("Item "+i);
                branch.setExpanded(true);tree.add(branch);tree.setBounds(24,80,width-48,height-220);stage.addActor(tree);
            },()->{
                Vector2 a=point(tree,140,tree.getHeight()-70);down(a);check(tree.getSelected()==null,"Tree selection waits for release");move(a,new Vector2(a.x,a.y+130));up(new Vector2(a.x,a.y+130));
            },()->{check(tree.getScrollOffset()>0,"Vertical drag scrolls the tree");check(tree.getSelected()==null,"Tree pan does not accidentally select a node");});
            add(p+"tree-collapse-selection",()->{
                base(dark,"Tree view / 折叠后的选中项");tree=new UiTreeView(ui);branch=new UiTreeView.Node("Branch / 项目").add("Selected child");branch.setExpanded(true);tree.add(branch);
                tree.setBounds(24,80,width-48,height-220);stage.addActor(tree);tree.setSelected(branch.getChildren().get(0));
            },()->branch.setExpanded(false),()->check(tree.getSelected()==branch,"Collapsing a branch moves a hidden child selection to its visible ancestor"));
            add(p+"tree-touch-long-press",()->{
                base(dark,"Tree / 触摸长按菜单");count=0;tree=new UiTreeView(ui).interactionMode(UiTreeView.InteractionMode.TOUCH);
                branch=new UiTreeView.Node("Project / 项目").add("Main.java");tree.add(branch);tree.onContextMenu((node,at)->count++);
                tree.setBounds(24,80,width-48,height-220);stage.addActor(tree);
            },()->{Vector2 at=point(tree,120,tree.getHeight()-22);down(at);stage.act(.65f);up(at);},()->{
                check(count==1,"Tree long press invokes one context action");check(!branch.isExpanded(),"Long-press release does not also expand the branch");
            });
            add(p+"accordion-cancels-child-press",()->{
                base(dark,"Accordion / 折叠取消子控件操作");count=0;Table nested=new Table();button=new UiButton(ui,"Pending child action").onClick(()->count++);nested.add(button).width(220).height(44);
                Table content=new Table();content.add(nested).growX().height(100);accordion=new UiAccordion(ui,"Section",content,true);accordion.setBounds(24,height-340,width-48,190);stage.addActor(accordion);accordion.validate();
            },()->{Vector2 at=point(button,button.getWidth()*.5f,button.getHeight()*.5f);down(at);check(button.isPressed(),"Nested action has real Stage touch capture");accordion.setExpanded(false);up(at);},()->{
                check(count==0&&!button.isPressed(),"Collapsing a section cancels captured descendant presses");check(!accordion.getContent().isVisible(),"Collapsed content leaves both hit and focus traversal");
            });
            add(p+"menu-end-revealed",()->{
                scrollingBackground(dark,"Context menu / 键盘滚动定位");UiOverlays.MenuItem[] items=new UiOverlays.MenuItem[32];for(int i=0;i<items.length;i++)items[i]=UiOverlays.MenuItem.action("Command / 操作 "+i,null).shortcut("Ctrl+Shift+P");
                menu=ui.overlays().contextMenu(width*.4f,height-120,false,items);
            },()->{
                check(stage.getKeyboardFocus()==menu,"Pointer menu starts with no selected row");key(Input.Keys.END);
            },()->{
                Actor row=stage.getKeyboardFocus();check(row!=menu,"End focuses the last enabled menu row");
                Vector2 center=point(row,row.getWidth()*.5f,row.getHeight()*.5f);check(stage.hit(center.x,center.y,true)==row,"Keyboard-focused menu row is revealed inside its clipped viewport");bounds(menu,"Context menu fits the viewport");
            });
            add(p+"menu-live-scale",()->{
                base(dark,"Context menu / 实时缩放");menu=ui.overlays().contextMenu(width-20,height-100,true,
                    UiOverlays.MenuItem.action("Copy / 复制中文 😀",null).shortcut("Ctrl+C"),UiOverlays.MenuItem.action("Select all / 全选",null).shortcut("Ctrl+A"),UiOverlays.MenuItem.action("Disabled",null).disabled(true));
            },()->{ui.metrics().setFontScale(2);ui.metrics().setUiScale(1.5f);},()->bounds(menu,"Open menu recomputes its size when text and UI density change"));
            add(p+"modal-clears-wheel-owner",()->{
                scrollingBackground(dark,"Modal / 背景滚动隔离");stage.setScrollFocus(pane);
            },()->{dialog=ui.overlays().confirm("Confirm / 确认","The background must retain its scroll position.","Continue",null);check(stage.getScrollFocus()==null,"Opening a modal clears its background wheel owner");Vector2 p0=screen(new Vector2(5,5));stage.mouseMoved(Math.round(p0.x),Math.round(p0.y));stage.scrolled(0,2);},()->near(pane.getScrollY(),0,"Backdrop wheel cannot scroll the background"));
            add(p+"dialog-menu-owner-lifecycle",()->{
                base(dark,"Dialog-owned menu / 生命周期");dialog=ui.overlays().confirm("Owner dialog","Closing this dialog removes its transient menu.","Done",null);menu=ui.overlays().contextMenu(width*.5f,height*.5f,false,UiOverlays.MenuItem.action("Copy",null));
            },()->dialog.close(),()->{check(ui.overlays().dialogCount()==0&&ui.overlays().contextMenuCount()==0,"Closing a menu owner leaves no orphan overlay");check(stage.getFocusRoot()==null,"Focus scope returns to the application");});
            add(p+"lower-dialog-close-preserves-focus",()->{
                base(dark,"Nested dialogs / 顶层焦点");dialog=ui.overlays().confirm("Lower","First dialog","Continue",null);secondDialog=ui.overlays().confirm("Upper","Second dialog","Done",null);button=(UiButton)stage.getKeyboardFocus();
            },()->dialog.close(),()->check(stage.getKeyboardFocus()==button&&stage.getFocusRoot()==secondDialog,"Closing a lower dialog preserves the live top dialog and its focus"));
            add(p+"dialog-large-type-content",()->{
                base(dark,"Dialog / 大字号与长标题");ui.metrics().setFontScale(2);Table form=new Table();form.top().left();form.defaults().minWidth(0).growX();
                for(int i=0;i<12;i++){form.add(new UiLabel(ui,"Field / 字段 "+i,12)).padBottom(6);form.row();form.add(new UiTextField(ui,"Value / 请输入")).height(48).padBottom(12);form.row();}
                dialog=ui.overlays().dialog("Preferences / 应用偏好设置与外观配置","A bounded scrolling form / 标题、说明及底部操作必须保持在对话框内部。",form,"Apply / 应用",null);
            },()->{},()->{
                Actor card=(Actor)field(dialog,"card"),header=(Actor)field(dialog,"header"),footer=(Actor)field(dialog,"footer"),body=(Actor)field(dialog,"contentScroll");
                bounds(card,"Large-type dialog card stays in the viewport");Vector2 top=point(header,0,0),bottom=point(footer,0,footer.getHeight()),bodyBottom=point(body,0,0),bodyTop=point(body,0,body.getHeight());
                check(body.getHeight()>0&&bodyBottom.y>=bottom.y&&bodyTop.y<=top.y+1,"Header, scrolling content and footer occupy separate bounded regions");
            });
            add(p+"tooltip-preserves-animation",()->{
                base(dark,"Tooltip / 保留组件动画");button=button("Hover / 悬停",24,height-170,()->{});unrelatedAction=Actions.delay(60);button.addAction(unrelatedAction);ui.overlays().tooltip(button,"A wrapped tooltip / 支持换行的提示文本");
            },()->{mouse(point(button,30,22));mouse(new Vector2(2,2));},()->check(button.getActions().contains(unrelatedAction,true),"Leaving a tooltip removes only its own delay action"));
            add(p+"toast-wrapped-200",()->{base(dark,"Notification / 自动换行");ui.metrics().setFontScale(2);},()->ui.overlays().toast("Saved successfully / 已保存。窄屏和大字号通知应该自动换行并保留关闭按钮。",UiOverlays.Tone.SUCCESS),()->{
                Actor toast=null;for(Actor actor:stage.getActors())if(actor.getClass().getSimpleName().equals("Toast"))toast=actor;
                check(toast!=null&&toast.getHeight()>52,"Long large-type notification expands vertically");bounds(toast,"Notification stays within the horizontal viewport");
            });
            add(p+"native-titlebar-cancelled-action",()->{
                base(dark,"Native title bar / 拖出取消");count=0;UiNativeWindowAdapter adapter=new UiNativeWindowAdapter(){public boolean isAvailable(){return true;}public void beginDrag(){}public void drag(){}public void endDrag(){}public void minimize(){count++;}public void toggleMaximize(){count++;}public boolean isMaximized(){return false;}public void close(){count++;}};
                UiNativeTitleBar title=new UiNativeTitleBar(ui,"Independent system window / 系统窗体",adapter);title.setBounds(24,height-180,width-48,44);stage.addActor(title);label=null;
            },()->{Actor title=stage.getRoot().findActor("native-window-titlebar");drag(point(title,title.getWidth()-20,22),point(title,title.getWidth()-20,-35));},()->check(count==0,"Releasing a title-bar button outside the bar does not invoke a system action"));
        }
        next();
    }
    private void typography(boolean dark,float scale) {
        base(dark,"Typography / 字体、标签与反馈");ui.metrics().setFontScale(scale);
        panel=new UiPanel(ui);panel.pad(18);panel.top().left();panel.defaults().minWidth(0).growX();
        label=new UiLabel(ui,"第一行 中文 😀\nSecond line\nThird line",14).medium();panel.add(label).padBottom(18);panel.row();
        alert=new UiAlert(ui,"Document saved / 已保存","中文自动换行和 Emoji 👨‍💻 应保持完整。The description must start beneath its title and remain inside the alert, even when the font is enlarged.",UiAlert.Tone.SUCCESS);
        panel.add(alert).padBottom(18);panel.row();
        panel.add(new UiBadge(ui,"Status / 状态 / Ready",UiBadge.Tone.SUCCESS)).maxWidth(180).left().padBottom(18);panel.row();
        panel.add(new UiSteps(ui,"Create / 创建","Review / 审核","Publish / 发布").current(1)).padBottom(18);panel.row();
        UiTimeline timeline=new UiTimeline(ui).addEvent("10:20","Project created / 创建项目","A responsive timeline description / 自动换行的时间线描述。",UiBadge.Tone.ACCENT).addEvent("10:35","Review completed / 审核完成","Ready for publication / 可以发布。",UiBadge.Tone.SUCCESS);
        panel.add(timeline);pane=new UiScrollPane(ui,panel);pane.setScrollingDisabled(true,false);pane.setBounds(16,24,width-32,height-120);stage.addActor(pane);
    }
    private void scrollingBackground(boolean dark,String title) {
        base(dark,title);Table content=new Table();content.top().left();for(int i=0;i<40;i++){content.add(new UiLabel(ui,"Scrollable background row "+i)).growX().height(44);content.row();}
        pane=new UiScrollPane(ui,content);pane.setBounds(16,30,width-32,height-130);stage.addActor(pane);pane.validate();
    }
    private void base(boolean dark,String title) {
        while(ui.overlays().dismissTop()){}stage.act(6);stage.cancelInteraction();stage.clear();ui.setTheme(dark?UiTheme.dark():UiTheme.light());ui.setLocale("en");ui.metrics().setFontScale(1);ui.metrics().setUiScale(1);
        UiLabel heading=new UiLabel(ui,title,18).medium();heading.setBounds(20,height-58,width-40,38);stage.addActor(heading);
        UiLabel detail=new UiLabel(ui,width+" × "+height+" · actual GL · mouse / keyboard / touch",11);detail.setBounds(20,height-86,width-40,24);stage.addActor(detail);
    }
    private UiButton button(String text,float x,float y,Runnable action) { UiButton b=new UiButton(ui,text,UiButton.Variant.SECONDARY);b.onClick(action);b.setBounds(x,y,Math.min(240,width-48),44);stage.addActor(b);return b; }
    private void pageTap(int target) {
        pagination.validate();int[] targets=(int[])field(pagination,"targets");float[] left=(float[])field(pagination,"targetLeft"),w=(float[])field(pagination,"targetWidth");
        for(int i=0;i<targets.length;i++)if(targets[i]==target){tap(point(pagination,left[i]+w[i]*.5f,pagination.getHeight()*.5f));return;}throw new AssertionError("Missing page target "+target);
    }
    private Vector2 point(Actor actor,float x,float y){return actor.localToStageCoordinates(new Vector2(x,y));}
    private Vector2 screen(Vector2 p){return stage.stageToScreenCoordinates(new Vector2(p));}
    private void down(Vector2 p){Vector2 s=screen(p);stage.touchDown(Math.round(s.x),Math.round(s.y),0,Input.Buttons.LEFT);}
    private void up(Vector2 p){Vector2 s=screen(p);stage.touchUp(Math.round(s.x),Math.round(s.y),0,Input.Buttons.LEFT);}
    private void move(Vector2 a,Vector2 b){for(int i=1;i<=10;i++){Vector2 s=screen(new Vector2(a).lerp(b,i/10f));stage.touchDragged(Math.round(s.x),Math.round(s.y),0);}}
    private void drag(Vector2 a,Vector2 b){down(a);move(a,b);up(b);}
    private void tap(Vector2 p){down(p);up(p);}
    private void tap(Actor actor){tap(point(actor,actor.getWidth()*.5f,actor.getHeight()*.5f));}
    private void mouse(Vector2 p){Vector2 s=screen(p);stage.mouseMoved(Math.round(s.x),Math.round(s.y));stage.act(.016f);}
    private void key(int key){stage.keyDown(key);stage.keyUp(key);}
    private static Object field(Object owner,String name){for(Class<?> c=owner.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(owner);}catch(NoSuchFieldException ignored){}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}throw new IllegalArgumentException(name);}
    private void bounds(Actor actor,String message){Vector2 p=point(actor,0,0);check(p.x>=-.1f&&p.y>=-.1f&&p.x+actor.getWidth()<=stage.getWidth()+.1f&&p.y+actor.getHeight()<=stage.getHeight()+.1f,message);}
    private void near(float actual,float expected,String message){check(Math.abs(actual-expected)<.75f,message+" ["+actual+" / "+expected+"]");}
    private void check(boolean value,String message){if(!value)throw new AssertionError(message);report.append("PASS ").append(steps.get(index).name).append(": ").append(message).append('\n');}
    private void add(String name,Runnable setup,Runnable action,Runnable verify){steps.add(new Step(name,setup,action,verify));}
    private void next(){frames=phase=0;System.out.println("COMPONENT_QA_START "+steps.get(index).name);steps.get(index).setup.run();}
    @Override public void render(){
        if(finished)return;
        try{
            super.render();frames++;boolean ready=ui.fonts().pendingGlyphCount()==0&&ui.fonts().pendingPageCount()==0;
            if(frames<18||!ready&&frames<900)return;check(ready,"Incremental glyph queues settle");
            if(phase==0){steps.get(index).action.run();phase=1;frames=0;return;}
            steps.get(index).verify.run();super.render();capture(steps.get(index).name+".png");writeReports();
            if(++index<steps.size())next();else{finished=true;System.out.println("COMPONENT_EXPERIENCE_QA_OK captures="+steps.size()+" size="+width+"x"+height);Gdx.app.exit();}
        }catch(RuntimeException|AssertionError error){finished=true;report.append("FAIL ").append(steps.get(index).name).append(": ").append(error).append('\n');capture(steps.get(index).name+"-FAILED.png");writeReports();throw new IllegalStateException("Component QA failed at "+steps.get(index).name,error);}
    }
    private void capture(String name){FileHandle file=new FileHandle(output).child(name);file.parent().mkdirs();Pixmap pixels=ScreenUtils.getFrameBufferPixmap(0,0,Gdx.graphics.getBackBufferWidth(),Gdx.graphics.getBackBufferHeight());try{PixmapIO.writePNG(file,pixels,-1,true);}finally{pixels.dispose();}manifest.append(name).append('\t').append(Gdx.graphics.getBackBufferWidth()).append('\t').append(Gdx.graphics.getBackBufferHeight()).append('\n');System.out.println("COMPONENT_QA_CAPTURE "+name);}
    private void writeReports(){FileHandle root=new FileHandle(output);root.mkdirs();root.child("interaction-report.txt").writeString(report.toString(),false,"UTF-8");root.child("capture-manifest.tsv").writeString(manifest.toString(),false,"UTF-8");}
}
