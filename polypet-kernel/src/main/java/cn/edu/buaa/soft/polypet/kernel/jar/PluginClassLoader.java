package cn.edu.buaa.soft.polypet.kernel.jar;

import java.net.URL;
import java.net.URLClassLoader;

/** 继承 URLClassLoader 的父优先规则，让每个包独立加载，并共享宿主的 API 类型。 */
final class PluginClassLoader extends URLClassLoader {

    PluginClassLoader(URL shadowJar, ClassLoader parent) {
        super(new URL[]{shadowJar}, parent);
    }
}
