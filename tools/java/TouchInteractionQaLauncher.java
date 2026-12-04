import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application;
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.PixmapIO;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.ScreenUtils;
import com.lzt841.gdxui.*;
import com.lzt841.gdxui.freetype.UiFreeType;
import com.lzt841.gdxui.graph.UiCanvas;
import com.lzt841.gdxui.graph.UiMindMap;
import com.lzt841.gdxui.graph.UiNodeGraph;
import com.lzt841.gdxui.graph.UiWorkflow;
import com.lzt841.gdxui.widget.*;
import java.lang.reflect.Field;
import java.util.*;

/** Real GL captures and in-process input assertions, without OS input injection. */
public final class TouchInteractionQaLauncher extends UiApplication {
    private static final String[] TABS = {"Overview", "Activity", "Reports", "Settings", "Integrations", "Advanced"};
    private final int width, height;
    private final String output;
    private final List<Step> steps = new ArrayList<Step>();
    private final List<String> failures = new ArrayList<String>();
    private final StringBuilder report = new StringBuilder();
    private int index, frames;
    private UiTabs tabs;
    private UiSelect select;
    private UiColorPicker color;
    private UiDateTimePicker date;
    private UiFilePicker file;
    private UiSegmentedControl segmented;
    private UiChip chip;
    private UiNumberField number;
    private UiAccordion accordion;
    private UiNodeGraph graph;
    private UiWorkflow workflow;
    private UiMindMap mindMap;
    private boolean chipDismissed;
    private boolean chipSelected;
    private int chipClicks;
    private static final class Step {
        final String name; final Runnable setup, verify;
        Step(String name, Runnable setup, Runnable verify) { this.name=name; this.setup=setup; this.verify=verify; }
    }
    private TouchInteractionQaLauncher(int w, int h, String output) { width=w; height=h; this.output=output; }
    public static void main(String[] args) {
        int w=Integer.parseInt(args[0]), h=Integer.parseInt(args[1]);
        UiFreeType.installDefault();
        Lwjgl3ApplicationConfiguration config = new Lwjgl3ApplicationConfiguration();
        config.setTitle("GdxUI small viewport QA"); config.setWindowedMode(w,h);
        config.setDecorated(false); config.setInitialVisible(false);
        config.setBackBufferConfig(8,8,8,8,24,8,4); config.useVsync(false); config.setForegroundFPS(60);
        new Lwjgl3Application(new TouchInteractionQaLauncher(w,h,args[2]),config);
    }
    @Override protected void build(UiContext context, UiStage view) {
        ui.setReducedMotion(true); ui.fonts().maxGlyphsPerUpdate=256;
        for (final boolean dark : new boolean[]{false,true}) {
            String prefix=dark?"dark/":"light/";
            add(prefix+"tabs-initial",()->{
                base(dark,"Tabs · 220px"); tabs=new UiTabs(ui,TABS);
                tabs.setBounds((width-220)*.5f,height-116,220,44); stage.addActor(tabs); stage.setKeyboardFocus(tabs);
            },()->check(tabs.getWidth()==220,"Tabs viewport stays 220px"));
            add(prefix+"tabs-end-visible",()->key(Input.Keys.END),()->{
                check(tabs.getSelectedIndex()==TABS.length-1,"END selects last tab");
                float left=4; for(int i=0;i<TABS.length-1;i++)left+=ui.fonts().mediumWidth(TABS[i],12)+26;
                float item=ui.fonts().mediumWidth(TABS[TABS.length-1],12)+26, scroll=num(tabs,"scroll");
                check(scroll>0 && left-scroll>=2 && left+item-scroll<=218,"Last tab is fully revealed");
                tap(tabs.getX()+left-scroll+item*.5f,tabs.getY()+22);
                check(tabs.getSelectedIndex()==TABS.length-1,"Revealed last tab accepts touch");
            });
            add(prefix+"tabs-swipe",()->{
                int selected=tabs.getSelectedIndex(); float before=num(tabs,"scroll");
                drag(tabs.getX()+24,tabs.getY()+22,tabs.getX()+192,tabs.getY()+22);
                check(tabs.getSelectedIndex()==selected,"Tab swipe does not select");
                check(num(tabs,"scroll")<before,"Tab swipe scrolls strip");
            },()->{});
            add(prefix+"segmented-control",()->{
                base(dark,"Segmented control");segmented=new UiSegmentedControl(ui,"Day","Week","Month");
                segmented.setBounds(10,height-116,220,44);stage.addActor(segmented);
                tap(segmented.getX()+segmented.getWidth()*.82f,segmented.getY()+segmented.getHeight()*.5f);
            },()->check(segmented.getSelectedIndex()==2,"Touch selects the pressed segment"));
            add(prefix+"chip-actions",()->{
                base(dark,"Chip actions");chipDismissed=false;chipSelected=false;chipClicks=0;
                chip=new UiChip(ui,"Filter").dismissible(()->chipDismissed=true);
                chip.setBounds(10,height-116,112,44);
                chip.onSelectionChanged(value->chipSelected=value);
                chip.onClick(()->chipClicks++);
                stage.addActor(chip);tapCenter(chip);tap(chip.getX()+chip.getWidth()-15,chip.getY()+chip.getHeight()*.5f);
            },()->{
                check(chipSelected && chip.isSelected(),"Body touch selects the chip");
                check(chipDismissed,"Close target receives touch release");
                check(chipClicks==1,"Close touch does not fire the chip body callback");
            });
            add(prefix+"number-stepper",()->{
                base(dark,"Numeric input");number=new UiNumberField(ui,0,9,1,4);
                number.setBounds(10,height-116,220,44);stage.addActor(number);number.validate();tapCenter(number.incrementButton());
            },()->check(number.getValue()==5,"Integrated plus button increments by one on touch"));
            add(prefix+"accordion-toggle",()->{
                base(dark,"Accordion");accordion=new UiAccordion(ui,"Preferences",new UiLabel(ui,"Grouped settings",12),false);
                accordion.setBounds(10,height-150,220,116);stage.addActor(accordion);accordion.validate();
                tap(accordion.getX()+accordion.getWidth()*.5f,accordion.getY()+accordion.getHeight()-22);
            },()->check(accordion.isExpanded(),"Header touch expands the section"));
            add(prefix+"select-open",()->{
                base(dark,"Select · 20 items"); String[] items=new String[20];
                for(int i=0;i<20;i++)items[i]=String.format(Locale.ROOT,"Item %02d",i+1);
                select=new UiSelect(ui,items); select.setBounds(10,height-116,220,44); stage.addActor(select); tapCenter(select);
            },()->{
                check(select.isOpen() && select.getSelectedIndex()==0,"Touch opens select without submitting");
                check(num(popup(select),"ROW")==44,"Select rows are 44px");
            });
            add(prefix+"select-scrolled",()->{
                Object p=popup(select); float x=num(p,"panelX")+60;
                float y=num(p,"panelY")+num(p,"panelHeight")-4-Math.min(2.5f,(num(p,"panelHeight")-8)/88)*44;
                down(x,y); check(select.getSelectedIndex()==0,"Press does not commit select");
                for(int i=1;i<=4;i++)move(x,y+i*22); up(x,y+88);
                check(select.isOpen() && select.getSelectedIndex()==0,"Select drag keeps selection and popup");
                check(num(p,"scroll")>0,"Select drag scrolls");
            },()->{});
            add(prefix+"select-end-committed",()->{key(Input.Keys.END); key(Input.Keys.ENTER);},()->{
                check(select.getSelectedIndex()==19 && !select.isOpen(),"END ENTER selects last item and closes");
            });
            add(prefix+"color-open",()->{
                base(dark,"Color picker"); color=new UiColorPicker(ui); color.setBounds(10,height-116,220,44); stage.addActor(color); tapCenter(color);
            },()->{ check(color.isOpen(),"Color opens by touch"); verifyViewport(color);
                check(((Actor)field(popup(color),"hexField")).getHeight()==44,"Hex input is 44px"); });
            add(prefix+"color-navigated",()->{navigate(color,2); navigate(color,3);},()->verifyViewport(color));
            add(prefix+"color-closed",()->tap(1,1),()->check(!color.isOpen(),"Outside touch closes color"));
            add(prefix+"date-open",()->{
                base(dark,"Date and time"); date=new UiDateTimePicker(ui).mode(UiDateTimePicker.Mode.DATE_TIME).setValue(new UiDateTime(2026,12,1,14,35));
                date.setBounds(10,height-116,220,44); stage.addActor(date); tapCenter(date);
            },()->{check(date.isOpen(),"Date opens by touch");verifyViewport(date); check(num(popup(date),"DAY_HEIGHT")==44,"Calendar rows are 44px");});
            add(prefix+"date-navigated",()->{navigate(date,2);navigate(date,3);},()->verifyViewport(date));
            add(prefix+"date-cancelled",()->{
                Object p=popup(date);tap(num(p,"x")+num(p,"panelWidth")-146,num(p,"y")+34);
            },()->{ check(!date.isOpen(),"Calendar cancel remains reachable");
                check(date.getValue().equals(new UiDateTime(2026,12,1,14,35)),"Calendar cancel preserves value"); });
            add(prefix+"file-open",()->{
                base(dark,"File browser");file=new UiFilePicker(ui,fixtureFiles()).mode(UiFilePicker.Mode.SAVE_FILE);
                file.setBounds(10,height-116,220,44);stage.addActor(file);tapCenter(file);
            },()->{check(file.isOpen(),"File browser opens by touch");verifyViewport(file);
                check(((Actor)field(popup(file),"fileName")).getHeight()==44,"Filename input is 44px");});
            add(prefix+"file-navigated",()->{navigate(file,2);navigate(file,3);},()->verifyViewport(file));
            add(prefix+"file-name-focused",()->key(Input.Keys.TAB),()->{
                check(stage.getKeyboardFocus()==field(popup(file),"fileName"),"TAB focuses filename");verifyViewport(file);
            });
            add(prefix+"file-closed",()->key(Input.Keys.ESCAPE),()->{
                check(!file.isOpen() && file.getValue().isEmpty(),"Escape closes without submitting file");
            });
            add(prefix+"node-graph-drag-undo",()->{
                base(dark,"Node graph editing");
                graph=new UiNodeGraph(ui).snap(false);graph.setBounds(10,24,220,150);
                UiNodeGraph.Node node=graph.addNode("drag","Drag me","Undo restores position",20,24).size(100,58);
                graph.setPan(0,0);stage.addActor(graph);
                Vector2 start=canvasPoint(graph,70,53),end=canvasPoint(graph,104,75);
                drag(start.x,start.y,end.x,end.y);
                check(Math.abs(graph.getNodes().first().x-20)>1,"Touch drag moves the selected node");
                check(graph.undo(),"Node drag creates an undo step");
                check(Math.abs(graph.getNodes().first().x-20)<.01f && graph.getSelection().size==1,
                    "Undo restores position and selected node");
            },()->{});
            add(prefix+"node-graph-pinch-cancel",()->{
                base(dark,"Canvas pinch editing");
                graph=new UiNodeGraph(ui).snap(false);graph.setBounds(10,24,220,150);
                UiNodeGraph.Node node=graph.addNode("pinch","Pinch me","Edit rolls back",20,24).size(100,58);
                graph.setPan(0,0);stage.addActor(graph);
                Vector2 start=canvasPoint(graph,70,53),second=canvasPoint(graph,186,112);
                down(0,start.x,start.y);move(0,start.x+12,start.y+5);
                down(1,second.x,second.y);
                check(Math.abs(graph.getNodes().first().x-20)<.01f,"Second finger cancels and rolls back node editing");
                move(1,second.x+36,second.y);
                check(graph.getZoom()>1,"Two-finger gesture zooms the canvas");
                check(graph.getSelection().size==1 && "pinch".equals(graph.getSelection().first().id),
                    "Pinch takeover preserves the active node selection");
                up(1,second.x+36,second.y);up(0,start.x+12,start.y+5);
            },()->{});
            add(prefix+"workflow-pinch-cancel",()->{
                base(dark,"Workflow editing");
                workflow=new UiWorkflow(ui).gridSnap(false);workflow.setBounds(10,24,220,150);
                UiWorkflow.Step step=workflow.addStep("task","Task",UiWorkflow.StepType.TASK,20,24);
                workflow.addStep("end","End",UiWorkflow.StepType.END,20,116);
                workflow.setPan(0,0);stage.addActor(workflow);
                Vector2 start=canvasPoint(workflow,step.x+step.width*.5f,step.y+step.height*.5f);
                Vector2 second=canvasPoint(workflow,190,115);
                down(0,start.x,start.y);move(0,start.x+12,start.y+6);
                down(1,second.x,second.y);
                check(Math.abs(workflow.getSteps().first().x-20)<.01f,"Pinch cancels an in-progress workflow drag");
                check(workflow.getSelection().size==1 && "task".equals(workflow.getSelection().first().id),
                    "Workflow selection survives pinch cancellation");
                move(1,second.x+32,second.y);
                check(workflow.getZoom()>1,"Workflow supports two-finger zoom");
                up(1,second.x+32,second.y);up(0,start.x+12,start.y+6);
            },()->{});
            add(prefix+"workflow-tap-preserves-position",()->{
                base(dark,"Workflow tap versus drag");
                workflow=new UiWorkflow(ui);workflow.setBounds(10,24,220,150);
                UiWorkflow.Step step=workflow.addStep("task","Task",UiWorkflow.StepType.TASK,25,29);
                workflow.setPan(0,0);stage.addActor(workflow);
                Vector2 center=canvasPoint(workflow,step.x+step.width*.5f,step.y+step.height*.5f);
                tap(center.x,center.y);
                check(Math.abs(workflow.getSteps().first().x-25)<.01f && Math.abs(workflow.getSteps().first().y-29)<.01f,
                    "A tap selects a workflow step without snapping its position");
            },()->{});
            add(prefix+"mind-map-pinch-cancel",()->{
                base(dark,"Mind map editing");
                mindMap=new UiMindMap(ui).snap(false);mindMap.setBounds(10,24,220,150);
                UiMindMap.MindNode root=mindMap.addRoot("root","Root idea");
                mindMap.addChild(root,"child","Child idea");mindMap.fitToContent();stage.addActor(mindMap);
                Vector2 start=canvasPoint(mindMap,root.x+root.width*.5f,root.y+root.height*.5f);
                Vector2 second=canvasPoint(mindMap,190,115);float originalX=root.x,initialZoom=mindMap.getZoom();
                down(0,start.x,start.y);move(0,start.x+12,start.y+6);
                down(1,second.x,second.y);
                check(Math.abs(mindMap.getNodes().first().x-originalX)<.01f,"Pinch cancels an in-progress mind-map drag");
                check(mindMap.getSelection().size==1 && "root".equals(mindMap.getSelection().first().id),
                    "Mind-map selection survives pinch cancellation");
                move(1,second.x+32,second.y);
                check(mindMap.getZoom()>initialZoom,"Mind map supports two-finger zoom");
                up(1,second.x+32,second.y);up(0,start.x+12,start.y+6);
            },()->{});
            add(prefix+"mind-map-tap-preserves-position",()->{
                base(dark,"Mind map tap versus drag");
                mindMap=new UiMindMap(ui);mindMap.setBounds(10,24,220,150);
                UiMindMap.MindNode root=mindMap.addRoot("root","Root idea");
                mindMap.addChild(root,"child","Child idea");mindMap.fitToContent();stage.addActor(mindMap);
                float x=root.x,y=root.y;
                Vector2 center=canvasPoint(mindMap,root.x+root.width*.5f,root.y+root.height*.5f);
                tap(center.x,center.y);
                check(Math.abs(mindMap.find("root").x-x)<.01f && Math.abs(mindMap.find("root").y-y)<.01f,
                    "A tap selects a mind-map node without snapping its layout");
            },()->{});
        }
        next();
    }
    private void add(String name,Runnable setup,Runnable verify){steps.add(new Step(name,setup,verify));}
    private void base(boolean dark,String title){
        close();stage.cancelTouchFocus();stage.setKeyboardFocus(null);stage.setScrollFocus(null);stage.clear();
        ui.setTheme(dark?UiTheme.dark():UiTheme.light());
        UiLabel heading=new UiLabel(ui,title,16).medium();heading.setBounds(10,height-40,width-20,28);stage.addActor(heading);
        UiLabel size=new UiLabel(ui,width+" × "+height+" · actual GL",11);size.setBounds(10,height-65,width-20,22);stage.addActor(size);
    }
    private void close(){if(select!=null)select.close();if(color!=null)color.close();if(date!=null)date.close();if(file!=null)file.close();}
    private void next(){frames=0;Step step=steps.get(index);System.out.println("TOUCH_QA_START: "+step.name);try{step.setup.run();}catch(RuntimeException|AssertionError e){fail(e);}}
    @Override public void render(){
        super.render();if(++frames<18 || ui.fonts().pendingGlyphCount()>0 && frames<600)return;
        Step step=steps.get(index);try{check(ui.fonts().pendingGlyphCount()==0,"Glyph queue settles");step.verify.run();}catch(RuntimeException|AssertionError e){fail(e);}
        FileHandle image=new FileHandle(output).child(step.name+".png");image.parent().mkdirs();
        Pixmap pixels=ScreenUtils.getFrameBufferPixmap(0,0,Gdx.graphics.getBackBufferWidth(),Gdx.graphics.getBackBufferHeight());
        PixmapIO.writePNG(image,pixels,-1,true);pixels.dispose();System.out.println("TOUCH_QA_CAPTURE: "+step.name);
        if(++index<steps.size()){next();return;}
        new FileHandle(output).child("interaction-report.txt").writeString(report.toString(),false,"UTF-8");
        System.out.println("TOUCH_QA_FINISHED: "+width+"x"+height+", captures="+steps.size()+", failures="+failures.size());
        if(!failures.isEmpty())throw new IllegalStateException("Touch QA failed: "+failures);
        System.out.println("TOUCH_INTERACTION_QA_OK");Gdx.app.exit();
    }
    private void verifyViewport(Object owner){
        Object p=popup(owner),v=field(p,"viewport");float x=num(v,"panelX"),y=num(v,"panelY"),w=num(v,"panelWidth"),h=num(v,"panelHeight");
        check(x>=7.5f && y>=7.5f && x+w<=stage.getWidth()-7.5f && y+h<=stage.getHeight()-7.5f,"Popup frame fits stage margins");
        check(((Actor)p).getScaleX()==1 && ((Actor)p).getScaleY()==1,"Popup clips instead of shrinking touch targets");
    }
    private void navigate(Object owner,int direction){
        Object v=field(popup(owner),"viewport");if(!(Boolean)field(v,"scrolling"))return;
        String axis=direction==3?"scrollX":"scrollY";
        float maximum=Math.max(0,num(v,direction==3?"contentWidth":"contentHeight")-num(v,direction==3?"viewWidth":"viewHeight"));
        for(int i=0;i<20;i++)tap(num(v,"panelX")+(num(v,"panelWidth")-176)*.5f+(direction+.5f)*44,num(v,"panelY")+26);
        check(Math.abs(num(v,axis)-maximum)<.1f,"44px navigation reaches "+axis+" end");
    }
    private void tapCenter(Actor actor){Vector2 p=actor.localToStageCoordinates(new Vector2(actor.getWidth()*.5f,actor.getHeight()*.5f));tap(p.x,p.y);}
    private void tap(float x,float y){down(x,y);up(x,y);}
    private void drag(float x,float y,float xx,float yy){down(x,y);for(int i=1;i<=6;i++)move(x+(xx-x)*i/6,y+(yy-y)*i/6);up(xx,yy);}
    private Vector2 screen(float x,float y){return stage.stageToScreenCoordinates(new Vector2(x,y));}
    private Vector2 canvasPoint(UiCanvas canvas,float x,float y){return canvas.localToStageCoordinates(new Vector2(canvas.getPanX()+x*canvas.getZoom(),canvas.getPanY()+y*canvas.getZoom()));}
    private void down(float x,float y){down(0,x,y);}
    private void down(int pointer,float x,float y){Vector2 p=screen(x,y);stage.touchDown(Math.round(p.x),Math.round(p.y),pointer,Input.Buttons.LEFT);}
    private void move(float x,float y){move(0,x,y);}
    private void move(int pointer,float x,float y){Vector2 p=screen(x,y);stage.touchDragged(Math.round(p.x),Math.round(p.y),pointer);}
    private void up(float x,float y){up(0,x,y);}
    private void up(int pointer,float x,float y){Vector2 p=screen(x,y);stage.touchUp(Math.round(p.x),Math.round(p.y),pointer,Input.Buttons.LEFT);}
    private void key(int key){stage.keyDown(key);stage.keyUp(key);}
    private void check(boolean ok,String message){if(!ok)throw new AssertionError(message);report.append("PASS ").append(steps.get(index).name).append(": ").append(message).append('\n');}
    private void fail(Throwable error){String text=steps.get(index).name+": "+error;failures.add(text);report.append("FAIL ").append(text).append('\n');System.err.println("TOUCH_QA_FAIL: "+text);}
    private static Object popup(Object owner){Object p=field(owner,"popup");if(p==null)throw new AssertionError("Popup is not open");return p;}
    private static float num(Object owner,String name){return ((Number)field(owner,name)).floatValue();}
    private static Object field(Object owner,String name){
        Class<?> type=owner.getClass();while(type!=null){try{Field f=type.getDeclaredField(name);f.setAccessible(true);return f.get(owner);}catch(NoSuchFieldException e){type=type.getSuperclass();}catch(IllegalAccessException e){throw new IllegalStateException(e);}}
        throw new IllegalStateException("Missing QA field "+owner.getClass().getName()+"."+name);
    }
    private static UiFileSystemAdapter fixtureFiles(){return new UiFileSystemAdapter(){
        @Override public List<Entry> roots(){return Collections.singletonList(new Entry("Workspace","/workspace",Kind.DIRECTORY));}
        @Override public List<Entry> list(String path){List<Entry> rows=new ArrayList<Entry>();rows.add(new Entry("assets","/workspace/assets",Kind.DIRECTORY));for(int i=1;i<=25;i++){String n=String.format(Locale.ROOT,"document-%02d.md",i);rows.add(new Entry(n,"/workspace/"+n,Kind.FILE));}return rows;}
        @Override public String parent(String path){return "/workspace".equals(path)?null:"/workspace";}
    };}
    @Override public void dispose(){close();super.dispose();}
}
