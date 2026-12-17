package com.example.mylauncher

import android.animation.ObjectAnimator
import android.app.ActivityOptions
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.LinearInterpolator
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView

data class AppItem(val label: String, val pkg: String, val icon: Drawable)

// Пружинная анимация свойства View (физика, как в iOS, а не линейный tween)
fun View.spring(
    prop: DynamicAnimation.ViewProperty,
    target: Float,
    stiffness: Float = SpringForce.STIFFNESS_LOW,
    ratio: Float = SpringForce.DAMPING_RATIO_LOW_BOUNCY
) {
    val anim = SpringAnimation(this, prop)
    anim.spring = SpringForce(target).setStiffness(stiffness).setDampingRatio(ratio)
    anim.start()
}

class MainActivity : AppCompatActivity() {

    private lateinit var grid: RecyclerView
    private lateinit var dock: RecyclerView
    private val apps = mutableListOf<AppItem>()
    private val wiggleAnims = mutableListOf<ObjectAnimator>()
    private var editMode = false
    private var askedDefault = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        grid = findViewById(R.id.grid)
        dock = findViewById(R.id.dock)
        grid.layoutManager = GridLayoutManager(this, 4)
        dock.layoutManager = GridLayoutManager(this, 4)

        // Тап по пустому месту выключает режим покачивания
        grid.setOnClickListener { stopWiggle() }

        loadApps()
        grid.post { askToBeDefault() }
    }

    override fun onResume() {
        super.onResume()
        // Возвращаемся на рабочий стол: сетка и док плавно проявляются
        grid.animate().alpha(1f).setDuration(250).start()
        dock.animate().alpha(1f).setDuration(250).start()
        playEntrance()
    }

    override fun onPause() {
        super.onPause()
        stopWiggle()
    }

    override fun onBackPressed() {
        // Домашний экран не закрывается назад; в режиме правки просто выходим из него
        if (editMode) stopWiggle()
    }

    private fun loadApps() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, 0)

        apps.clear()
        resolved
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(pm).toString().lowercase() }
            .forEach {
                apps.add(
                    AppItem(
                        it.loadLabel(pm).toString(),
                        it.activityInfo.packageName,
                        it.loadIcon(pm)
                    )
                )
            }

        grid.adapter = AppAdapter(
            items = apps,
            onClick = ::onAppTapped,
            onLongPress = ::startWiggle
        )
        dock.adapter = AppAdapter(
            items = apps.take(4),
            onClick = ::onAppTapped,
            onLongPress = ::startWiggle
        )
    }

    private fun isDefaultHome(): Boolean {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val info = packageManager.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)
        return info?.activityInfo?.packageName == packageName
    }

    // Если лаунчер открыт как обычное приложение, предлагаем сделать его главным экраном
    private fun askToBeDefault() {
        if (askedDefault || isDefaultHome()) return
        askedDefault = true
        AlertDialog.Builder(this)
            .setTitle("Сделать лаунчером по умолчанию?")
            .setMessage("Выберите MyLauncher как «Главный экран», чтобы он открывался по кнопке «Домой».")
            .setPositiveButton("Настройки") { _, _ ->
                try {
                    startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
                } catch (e: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS))
                }
            }
            .setNegativeButton("Позже", null)
            .show()
    }

    private fun onAppTapped(view: View, item: AppItem) {
        if (editMode) return
        launch(view, item)
    }

    // Открытие: иконка раскрывается на весь экран, сетка и док гаснут
    private fun launch(view: View, item: AppItem) {
        val intent = packageManager.getLaunchIntentForPackage(item.pkg) ?: return
        grid.animate().alpha(0f).setDuration(200).start()
        dock.animate().alpha(0f).setDuration(200).start()
        val options = ActivityOptions.makeScaleUpAnimation(
            view, 0, 0, view.width, view.height
        )
        startActivity(intent, options.toBundle())
    }

    // Появление: иконки влетают волной снизу с пружинным отскоком, док выезжает последним
    private fun playEntrance() {
        grid.post {
            for (i in 0 until grid.childCount) {
                val child = grid.getChildAt(i)
                val row = i / 4
                val col = i % 4
                val delay = (row * 70 + col * 30).toLong()

                child.alpha = 0f
                child.scaleX = 0.6f
                child.scaleY = 0.6f
                child.translationY = 160f

                child.postDelayed({
                    child.animate().alpha(1f).setDuration(180).start()
                    child.spring(DynamicAnimation.TRANSLATION_Y, 0f,
                        SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_LOW_BOUNCY)
                    child.spring(DynamicAnimation.SCALE_X, 1f,
                        SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_LOW_BOUNCY)
                    child.spring(DynamicAnimation.SCALE_Y, 1f,
                        SpringForce.STIFFNESS_MEDIUM, SpringForce.DAMPING_RATIO_LOW_BOUNCY)
                }, delay)
            }

            dock.translationY = 200f
            dock.spring(DynamicAnimation.TRANSLATION_Y, 0f,
                SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_LOW_BOUNCY)
        }
    }

    // Режим правки: иконки покачиваются, как на iOS
    private fun startWiggle() {
        if (editMode) return
        editMode = true
        for (i in 0 until grid.childCount) {
            val child = grid.getChildAt(i)
            val anim = ObjectAnimator.ofFloat(child, View.ROTATION, -2.5f, 2.5f).apply {
                duration = 110L + (i % 3) * 25L
                repeatCount = ObjectAnimator.INFINITE
                repeatMode = ObjectAnimator.REVERSE
                interpolator = LinearInterpolator()
            }
            anim.start()
            wiggleAnims.add(anim)
        }
    }

    private fun stopWiggle() {
        if (!editMode) return
        editMode = false
        wiggleAnims.forEach { it.cancel() }
        wiggleAnims.clear()
        for (i in 0 until grid.childCount) {
            grid.getChildAt(i).rotation = 0f
        }
    }
}

class AppAdapter(
    private val items: List<AppItem>,
    private val onClick: (View, AppItem) -> Unit,
    private val onLongPress: () -> Unit
) : RecyclerView.Adapter<AppAdapter.VH>() {

    inner class VH(v: View) : RecyclerView.ViewHolder(v) {
        val icon: ImageView = v.findViewById(R.id.icon)
        val label: TextView = v.findViewById(R.id.label)
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH =
        VH(LayoutInflater.from(parent.context).inflate(R.layout.item_app, parent, false))

    override fun getItemCount() = items.size

    override fun onBindViewHolder(h: VH, position: Int) {
        val item = items[position]
        h.icon.setImageDrawable(item.icon)
        h.label.text = item.label

        // Нажатие: иконка пружинисто сжимается, при отпускании отскакивает назад
        h.itemView.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.spring(DynamicAnimation.SCALE_X, 0.85f,
                        SpringForce.STIFFNESS_HIGH, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                    v.spring(DynamicAnimation.SCALE_Y, 0.85f,
                        SpringForce.STIFFNESS_HIGH, SpringForce.DAMPING_RATIO_NO_BOUNCY)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.spring(DynamicAnimation.SCALE_X, 1f,
                        SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_HIGH_BOUNCY)
                    v.spring(DynamicAnimation.SCALE_Y, 1f,
                        SpringForce.STIFFNESS_LOW, SpringForce.DAMPING_RATIO_HIGH_BOUNCY)
                }
            }
            false
        }
        h.itemView.setOnClickListener { onClick(h.icon, item) }
        h.itemView.setOnLongClickListener { onLongPress(); true }
    }
}
