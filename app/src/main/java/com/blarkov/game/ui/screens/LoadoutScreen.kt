package com.blarkov.game.ui.screens

import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.blarkov.game.config.ColorPalette
import com.blarkov.game.data.models.*
import com.blarkov.game.game.GameState
import com.blarkov.game.game.Screen
import com.blarkov.game.game.entities.WeaponInstance

@Composable
fun LoadoutScreen(gameState: GameState) {
    var selectedWeapon by remember { mutableStateOf(gameState.loadoutWeapon?.weapon?.id ?: "") }
    var selectedArmor by remember { mutableStateOf(gameState.loadoutArmor?.id ?: "") }
    var selectedHelmet by remember { mutableStateOf(gameState.loadoutHelmet?.id ?: "") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ColorPalette.PANEL_BG)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { gameState.setScreen(Screen.MAIN_MENU) }) {
                Icon(Icons.Default.ArrowBack, contentDescription = "Back", tint = ColorPalette.AMBER_PRIMARY)
            }
            Text("LOADOUT", color = ColorPalette.AMBER_PRIMARY, fontSize = 20.sp)
        }

        Spacer(Modifier.height(16.dp))

        // Weapon selection
        Text("PRIMARY WEAPON", color = ColorPalette.AMBER_DARK, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        val weapons = listOf(Weapons.PM_PISTOL, Weapons.USP_S, Weapons.PP19, Weapons.MP133,
            Weapons.AKS74U, Weapons.AK74M, Weapons.SKS, Weapons.RPK16)
        weapons.forEach { weapon ->
            LoadoutItemRow(
                name = weapon.displayName,
                detail = "${weapon.caliber.name} | ${weapon.fireMode.name} | ${weapon.magazineCapacity}rd",
                selected = selectedWeapon == weapon.id,
                onClick = {
                    selectedWeapon = weapon.id
                    gameState.loadoutWeapon = WeaponInstance.create(weapon, getDefaultAmmo(weapon))
                }
            )
        }

        Spacer(Modifier.height(16.dp))

        // Armor selection
        Text("ARMOR VEST", color = ColorPalette.AMBER_DARK, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        val armors = listOf(ArmorItems.PACA_VEST, ArmorItems.VEST_6B23, ArmorItems.FORT_ARMOR, ArmorItems.ZHUK_6A)
        armors.forEach { armor ->
            LoadoutItemRow(
                name = armor.displayName,
                detail = "Class ${armor.armorClass} | ${armor.maxDurability} HP | ${armor.weight}kg",
                selected = selectedArmor == armor.id,
                onClick = {
                    selectedArmor = armor.id
                    gameState.loadoutArmor = armor
                }
            )
        }

        Spacer(Modifier.height(16.dp))

        // Helmet selection
        Text("HELMET", color = ColorPalette.AMBER_DARK, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        val helmets = listOf(ArmorItems.RYS_T_HELMET, ArmorItems.ALTYN_HELMET)
        helmets.forEach { helmet ->
            LoadoutItemRow(
                name = helmet.displayName,
                detail = "Class ${helmet.armorClass} | ${helmet.maxDurability} HP | ${helmet.weight}kg",
                selected = selectedHelmet == helmet.id,
                onClick = {
                    selectedHelmet = helmet.id
                    gameState.loadoutHelmet = helmet
                }
            )
        }

        Spacer(Modifier.height(24.dp))

        // Weight summary
        val totalWeight = (gameState.loadoutWeapon?.weapon?.weight ?: 0f) +
                (gameState.loadoutArmor?.weight ?: 0f) +
                (gameState.loadoutHelmet?.weight ?: 0f)
        Text("Total Weight: ${"%.1f".format(totalWeight)} kg", color = ColorPalette.TAN_TEXT, fontSize = 14.sp)

        Spacer(Modifier.height(16.dp))

        // Deploy button
        Button(
            onClick = {
                if (gameState.loadoutWeapon != null) {
                    gameState.setScreen(Screen.IN_GAME)
                }
            },
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = ColorPalette.AMBER_PRIMARY),
            enabled = gameState.loadoutWeapon != null
        ) {
            Text("DEPLOY TO RAID", color = Color.Black, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
        }
    }
}

@Composable
private fun LoadoutItemRow(name: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .background(if (selected) ColorPalette.AMBER_GLOW else ColorPalette.PANEL_BG.copy(alpha = 0.5f))
            .border(1.dp, if (selected) ColorPalette.AMBER_PRIMARY else ColorPalette.PANEL_BORDER)
            .clickable(onClick = onClick)
            .padding(8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(name, color = ColorPalette.TAN_TEXT, fontSize = 12.sp)
            Text(detail, color = ColorPalette.AMBER_DARK, fontSize = 9.sp)
        }
        if (selected) {
            Text("[EQUIPPED]", color = ColorPalette.AMBER_PRIMARY, fontSize = 9.sp)
        }
    }
}

private fun getDefaultAmmo(weapon: Weapon): AmmoType {
    return when (weapon.caliber) {
        Caliber.CAL_9MM -> AmmoTypes.RIP_9MM
        Caliber.CAL_545 -> AmmoTypes.PS_545
        Caliber.CAL_762 -> AmmoTypes.PS_762
        Caliber.CAL_12GA -> AmmoTypes.BUCKSHOT_12GA
        Caliber.CAL_556 -> AmmoTypes.PS_545
        Caliber.CAL_762x51 -> AmmoTypes.PS_762
    }
}
