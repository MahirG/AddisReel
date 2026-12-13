package et.addisreel.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

// Native Titanium settings: one compact directory, focused detail views.
// No fictional membership, storage, payments or unavailable download controls.
@Composable
internal fun SettingsSignature(
    autoplay:Boolean,onAutoplay:(Boolean)->Unit,
    quality:String,onQuality:(String)->Unit,
    subtitles:Boolean,onSubtitles:(Boolean)->Unit,ownerAuthorized:Boolean,onOwnerChanged:(Boolean)->Unit,
    initialPage:String="home",navigationRequest:Int=0,personalized:Boolean=true,onPersonalized:(Boolean)->Unit={},onClearHistory:()->Unit={},onOpenAccount:()->Unit,onBecomeCreator:()->Unit={}
){
    var tour by rememberSaveable { mutableStateOf(false) }
    if(tour)WelcomeReplay{tour=false}
    var page by rememberSaveable { mutableStateOf(initialPage) }
    LaunchedEffect(navigationRequest,initialPage){page=initialPage}
    var accountRevision by rememberSaveable { mutableIntStateOf(0) }
    val context=LocalContext.current
    val version=remember(context){context.packageManager.getPackageInfo(context.packageName,0).versionName.orEmpty()}
    BackHandler(page!="home"){page="home"}
    Column(Modifier.fillMaxWidth(),verticalArrangement=Arrangement.spacedBy(12.dp)){
        if(page!="home"){
            Row(verticalAlignment=Alignment.CenterVertically){
                IconButton(onClick={page="home"}){Icon(Icons.Outlined.ArrowBack,"Back to settings",tint=AddisColors.textPrimary)}
                Text(when(page){"account"->"Account";"wallet"->"My wallet";"payment"->"Payment methods";"receipts"->"Purchase history";"appearance"->"Appearance";"update"->"App updates";"privacy"->"Privacy & security";"notifications"->"Notifications";"about"->"About AddisReel";else->"Settings"},style=AddisType.title,color=AddisColors.textPrimary,modifier=Modifier.weight(1f))
            }
            when(page){
                "account"->{LaunchedEffect(Unit){page="home";onOpenAccount()}}
                "wallet"->WalletSignature(onAccount=onOpenAccount,onReceipts={page="receipts"})
                "payment"->TitaniumCheckoutPanel(onWallet={page="wallet"},onReceipts={page="receipts"})
                "receipts"->key(accountRevision){PurchaseHistoryPanel(onAccount=onOpenAccount)}
                "appearance"->{AddisAppearancePicker(); BenaiahPicker()}
                "update"->InAppUpdatePanel()
                "notifications"->CinemaNotificationSettings()
                "privacy"->{
                    SettingGroup{
                        SettingToggle(Icons.Outlined.Tune,"Personalized discovery",personalized,onPersonalized)
                        SettingDivider()
                        SettingLink(Icons.Outlined.History,"Clear viewing history",onClick=onClearHistory)
                        SettingDivider()
                        SettingLink(Icons.Outlined.Lock,"Account access & recovery",onClick=onOpenAccount)
                    }
                    ViewerLockSettings()
                    Text("Profile display names stay on this device. Connected viewing history and saved stories sync when online.",style=AddisType.caption,color=AddisColors.textSecondary)
                }
                "about"->{
                    Text("Every story. A new world.",style=AddisType.headline,color=AddisColors.textPrimary)
                    Text("AddisReel · Ethiopian short-drama cinema",style=AddisType.description,color=AddisColors.textSecondary)
                    Text("Installed version "+version,style=AddisType.caption,color=AddisColors.textMuted)
                    LastUnexpectedExit()
                    SettingLink(Icons.Outlined.SystemUpdate,"Check for updates",onClick={page="update"})
                }
            }
        }else{
            OriginSectionHeading("Settings","Make AddisReel yours.")
            SettingGroup{
                SettingLink(Icons.Outlined.PersonOutline,"My account",onClick=onOpenAccount,detail="Manage access")
                SettingDivider()
                if(!ownerAuthorized){SettingLink(Icons.Outlined.Movie,"Become a Creator",onClick=onBecomeCreator,detail="Creator Studio");SettingDivider()}
                SettingLink(Icons.Outlined.SystemUpdate,"App updates",onClick={page="update"},detail=version)
            }
            SettingsLabel("Playback")
            SettingGroup{
                SettingToggle(Icons.Outlined.PlayCircleOutline,"Autoplay",autoplay,onAutoplay)
                SettingDivider()
                var qualityMenu by remember { mutableStateOf(false) }
                Box{
                    SettingLink(Icons.Outlined.Tune,"Video quality",onClick={qualityMenu=true},detail=quality)
                    DropdownMenu(expanded=qualityMenu,onDismissRequest={qualityMenu=false}){
                        listOf("Auto","Data saver","High").forEach{option->
                            DropdownMenuItem(text={Text(option)},onClick={onQuality(option);qualityMenu=false},trailingIcon={if(quality==option)Icon(Icons.Outlined.Check,null,tint=originAccent())})
                        }
                    }
                }
                SettingDivider()
                SettingToggle(Icons.Outlined.Subtitles,"Subtitles",subtitles,onSubtitles)
            }
            SettingsLabel("Preferences")
            SettingGroup{
                SettingLink(Icons.Outlined.Palette,"Appearance",onClick={page="appearance"})
                SettingDivider()
                SettingLink(Icons.Outlined.Lock,"Privacy & security",onClick={page="privacy"})
                SettingDivider()
                SettingLink(Icons.Outlined.NotificationsNone,"Notifications",onClick={page="notifications"})
                SettingDivider()
                SettingLink(Icons.Outlined.Movie,"Welcome tour",onClick={tour=true})
                SettingLink(Icons.Outlined.Info,"About AddisReel",onClick={page="about"})
            }
            SettingsLabel("Purchases")
            SettingGroup{
                SettingLink(Icons.Outlined.AccountBalanceWallet,"My wallet",onClick={page="wallet"})
                SettingDivider()
                SettingLink(Icons.Outlined.CreditCard,"Payment methods",onClick={page="payment"},detail="Not active")
                SettingDivider()
                SettingLink(Icons.Outlined.ReceiptLong,"Purchase history",onClick={page="receipts"})
            }
            Text("AddisReel · "+version,style=MaterialTheme.typography.labelSmall,color=AddisColors.textMuted,modifier=Modifier.align(Alignment.CenterHorizontally).padding(top=6.dp,bottom=4.dp))
        }
    }
}

@Composable private fun SettingsLabel(label:String){
    Text(label.uppercase(java.util.Locale.ROOT),style=AddisType.metadata,color=originAccent(),modifier=Modifier.padding(start=4.dp,top=4.dp))
}
@Composable private fun SettingGroup(content:@Composable ColumnScope.()->Unit){
    Surface(color=AddisColors.surface,shape=RoundedCornerShape(18.dp),modifier=Modifier.fillMaxWidth()){
        Column(content=content)
    }
}
@Composable private fun SettingDivider(){
    HorizontalDivider(Modifier.padding(start=54.dp,end=14.dp),color=AddisColors.border.copy(alpha=.25f))
}
@Composable private fun SettingLink(icon:ImageVector,title:String,onClick:()->Unit,detail:String?=null){
    Surface(onClick=onClick,color=AddisColors.surface,modifier=Modifier.fillMaxWidth().heightIn(min=56.dp)){
        Row(Modifier.padding(horizontal=14.dp,vertical=8.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
            Box(Modifier.size(30.dp).background(originAccent().copy(alpha=.08f),RoundedCornerShape(9.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=originAccent(),modifier=Modifier.size(18.dp))}
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(2.dp)){
                Text(title,style=AddisType.action,color=AddisColors.textPrimary)
                if(detail!=null)Text(detail,style=AddisType.caption,color=AddisColors.textSecondary)
            }
            Icon(Icons.Outlined.ChevronRight,null,tint=AddisColors.textMuted,modifier=Modifier.size(18.dp))
        }
    }
}
@Composable private fun SettingToggle(icon:ImageVector,title:String,checked:Boolean,onChecked:(Boolean)->Unit){
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp).padding(horizontal=14.dp,vertical=3.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)){
        Box(Modifier.size(30.dp).background(originAccent().copy(alpha=.08f),RoundedCornerShape(9.dp)),contentAlignment=Alignment.Center){Icon(icon,null,tint=originAccent(),modifier=Modifier.size(18.dp))}
        Text(title,style=AddisType.action,color=AddisColors.textPrimary,modifier=Modifier.weight(1f))
        Switch(checked=checked,onCheckedChange=onChecked,colors=originSwitchColors())
    }
}
